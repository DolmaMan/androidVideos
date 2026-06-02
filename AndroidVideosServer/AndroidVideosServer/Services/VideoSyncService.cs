using System.Text.RegularExpressions;
using AndroidVideosServer.Data;
using AndroidVideosServer.Helpers;   // Mp4FastStart, Mp4Duration
using AndroidVideosServer.Models;
using Microsoft.EntityFrameworkCore;

namespace AndroidVideosServer.Services;

public partial class VideoSyncService
{
    private readonly AppDbContext _db;
    private readonly string _videoResPath;

    [GeneratedRegex(@"^(.+)\s+\((\d+[pk]),\s*[^)]+\)\.(mp4|mkv|avi|mov)$", RegexOptions.IgnoreCase)]
    private static partial Regex FilePattern();

    private static readonly HashSet<string> VideoExtensions = [".mp4", ".mkv", ".avi", ".mov"];

    public VideoSyncService(AppDbContext db, IConfiguration config, IWebHostEnvironment env)
    {
        _db = db;
        var relative = config["VideoRes:Path"] ?? "../VideoRes";
        _videoResPath = Path.GetFullPath(Path.Combine(env.ContentRootPath, relative));
    }

    public async Task SyncAsync()
    {
        if (!Directory.Exists(_videoResPath))
        {
            Directory.CreateDirectory(_videoResPath);
            return;
        }

        var diskFiles = Directory.GetFiles(_videoResPath, "*.*", SearchOption.TopDirectoryOnly)
            .Where(f => VideoExtensions.Contains(Path.GetExtension(f).ToLower()))
            .ToList();

        // ── Pre-process: ensure all MP4 files are in fast-start format ────────
        // This moves the moov atom to the beginning of the file so ExoPlayer
        // can determine duration and seek without issuing HTTP range requests.
        foreach (var file in diskFiles.Where(f => f.EndsWith(".mp4", StringComparison.OrdinalIgnoreCase)
                                               || f.EndsWith(".mov", StringComparison.OrdinalIgnoreCase)))
        {
            var created = File.GetCreationTimeUtc(file);  // preserve before potential rewrite
            if (Mp4FastStart.EnsureFastStart(file))
                File.SetCreationTimeUtc(file, created);   // restore so AddedDate stays accurate
        }

        // ── Parse file names and read metadata ────────────────────────────────
        var byTitle = new Dictionary<string, List<(string Quality, string FilePath, long FileSize, long DurationMs, DateTime Created)>>();
        foreach (var file in diskFiles)
        {
            var match = FilePattern().Match(Path.GetFileName(file));
            if (!match.Success) continue;

            var title    = match.Groups[1].Value.Trim();
            var quality  = match.Groups[2].Value;
            var size     = new FileInfo(file).Length;
            var created  = File.GetCreationTimeUtc(file);
            var duration = ReadDurationMs(file);

            if (!byTitle.ContainsKey(title)) byTitle[title] = [];
            byTitle[title].Add((quality, file, size, duration, created));
        }

        var existingGroups = await _db.VideoGroups.Include(g => g.Files).ToListAsync();
        var groupByTitle   = existingGroups.ToDictionary(g => g.Title);
        var existingPaths  = existingGroups.SelectMany(g => g.Files).Select(f => f.FilePath).ToHashSet();

        foreach (var (title, fileInfos) in byTitle)
        {
            if (!groupByTitle.TryGetValue(title, out var group))
            {
                group = new VideoGroup { Title = title, AddedDate = fileInfos.Min(f => f.Created) };
                _db.VideoGroups.Add(group);
                groupByTitle[title] = group;
            }

            foreach (var (quality, filePath, fileSize, durationMs, _) in fileInfos)
            {
                if (!existingPaths.Contains(filePath))
                {
                    _db.VideoFiles.Add(new VideoFile
                    {
                        VideoGroup = group,
                        Quality    = quality,
                        FilePath   = filePath,
                        FileSize   = fileSize,
                        DurationMs = durationMs
                    });
                }
                else
                {
                    // Always refresh DurationMs from TagLib on each server start —
                    // this ensures the value is populated even if a previous run
                    // stored 0 (e.g. first run before TagLib was added).
                    var existing = existingGroups.SelectMany(g => g.Files)
                                                 .FirstOrDefault(f => f.FilePath == filePath);
                    if (existing != null && durationMs > 0)
                        existing.DurationMs = durationMs;
                }
            }
        }

        var currentPaths = byTitle.Values.SelectMany(v => v).Select(v => v.FilePath).ToHashSet();
        var staleFiles   = existingGroups.SelectMany(g => g.Files)
                               .Where(f => !currentPaths.Contains(f.FilePath)).ToList();
        _db.VideoFiles.RemoveRange(staleFiles);
        await _db.SaveChangesAsync();

        var emptyGroups = await _db.VideoGroups.Where(g => !g.Files.Any()).ToListAsync();
        if (emptyGroups.Count > 0)
        {
            _db.VideoGroups.RemoveRange(emptyGroups);
            await _db.SaveChangesAsync();
        }
    }

    /// <summary>
    /// Reads video duration from the local file.
    ///
    /// Strategy (two independent implementations so one always succeeds):
    ///   1. TagLib — high-level, handles many edge-cases.
    ///   2. Mp4Duration — pure C# mvhd atom parser, zero external deps.
    ///      Used when TagLib returns 0 or throws.
    /// </summary>
    private static long ReadDurationMs(string filePath)
    {
        // ── Attempt 1: TagLib ────────────────────────────────────────────────
        long ms = 0;
        try
        {
            using var f = TagLib.File.Create(filePath);
            ms = (long)f.Properties.Duration.TotalMilliseconds;
        }
        catch (Exception ex)
        {
            Console.Error.WriteLine(
                $"[Duration] TagLib failed for '{Path.GetFileName(filePath)}': {ex.Message}");
        }

        if (ms > 0)
        {
            Console.WriteLine($"[Duration] {Path.GetFileName(filePath)} = {ms} ms (TagLib)");
            return ms;
        }

        // ── Attempt 2: direct mvhd atom parser ──────────────────────────────
        ms = Mp4Duration.GetMs(filePath);
        if (ms > 0)
            Console.WriteLine($"[Duration] {Path.GetFileName(filePath)} = {ms} ms (mvhd)");
        else
            Console.Error.WriteLine(
                $"[Duration] Could not read duration for '{Path.GetFileName(filePath)}'");

        return ms;
    }
}
