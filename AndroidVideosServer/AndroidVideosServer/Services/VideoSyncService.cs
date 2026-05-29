using System.Text.RegularExpressions;
using AndroidVideosServer.Data;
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

            if (!byTitle.ContainsKey(title))
                byTitle[title] = [];
            byTitle[title].Add((quality, file, size, duration, created));
        }

        var existingGroups  = await _db.VideoGroups.Include(g => g.Files).ToListAsync();
        var groupByTitle    = existingGroups.ToDictionary(g => g.Title);
        var existingPaths   = existingGroups.SelectMany(g => g.Files).Select(f => f.FilePath).ToHashSet();

        foreach (var (title, fileInfos) in byTitle)
        {
            if (!groupByTitle.TryGetValue(title, out var group))
            {
                group = new VideoGroup
                {
                    Title = title,
                    AddedDate = fileInfos.Min(f => f.Created)
                };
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
                    // Update DurationMs if it was 0 (e.g. from a previous DB without this field)
                    var existing = existingGroups
                        .SelectMany(g => g.Files)
                        .FirstOrDefault(f => f.FilePath == filePath);
                    if (existing != null && existing.DurationMs == 0 && durationMs > 0)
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
    /// Reads the video duration directly from the local file using TagLib.
    /// Works for both fast-start and non-fast-start MP4 — no HTTP, no range requests.
    /// Returns 0 on failure.
    /// </summary>
    private static long ReadDurationMs(string filePath)
    {
        try
        {
            using var f = TagLib.File.Create(filePath);
            return (long)f.Properties.Duration.TotalMilliseconds;
        }
        catch
        {
            return 0;
        }
    }
}
