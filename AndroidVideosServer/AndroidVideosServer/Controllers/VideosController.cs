using System.Security.Claims;
using AndroidVideosServer.Data;
using AndroidVideosServer.DTOs;
using AndroidVideosServer.Models;
using Microsoft.AspNetCore.Mvc;
using Microsoft.EntityFrameworkCore;

namespace AndroidVideosServer.Controllers;

[ApiController]
[Route("api/videos")]
public class VideosController : ControllerBase
{
    private readonly AppDbContext _db;

    public VideosController(AppDbContext db) => _db = db;

    /// <summary>List all video groups sorted by date desc. Optionally filter by ?q=search.</summary>
    [HttpGet]
    public async Task<IActionResult> GetAll([FromQuery] string? q)
    {
        var userId = GetUserId();

        var query = _db.VideoGroups.Include(g => g.Files).AsQueryable();
        if (!string.IsNullOrWhiteSpace(q))
            query = query.Where(g => g.Title.Contains(q));

        var groups = await query.OrderByDescending(g => g.AddedDate).ToListAsync();

        var favoriteIds = userId.HasValue
            ? (await _db.Favorites
                .Where(f => f.UserId == userId.Value)
                .Select(f => f.VideoGroupId)
                .ToListAsync())
                .ToHashSet()
            : new HashSet<int>();

        var groupIds = groups.Select(g => g.Id).ToList();
        var commentCounts = await _db.Comments
            .Where(c => groupIds.Contains(c.VideoGroupId))
            .GroupBy(c => c.VideoGroupId)
            .Select(g => new { g.Key, Count = g.Count() })
            .ToDictionaryAsync(x => x.Key, x => x.Count);

        return Ok(groups.Select(g => ToDto(g, favoriteIds.Contains(g.Id), commentCounts.GetValueOrDefault(g.Id))));
    }

    /// <summary>Get a single video group with all quality variants.</summary>
    [HttpGet("{id:int}")]
    public async Task<IActionResult> GetById(int id)
    {
        var userId = GetUserId();
        var group = await _db.VideoGroups.Include(g => g.Files).FirstOrDefaultAsync(g => g.Id == id);
        if (group is null) return NotFound();

        var isFavorite = userId.HasValue
            && await _db.Favorites.AnyAsync(f => f.UserId == userId.Value && f.VideoGroupId == id);
        var commentCount = await _db.Comments.CountAsync(c => c.VideoGroupId == id);

        return Ok(ToDto(group, isFavorite, commentCount));
    }

    /// <summary>
    /// Stream a video file. Supports HTTP Range requests (required by Android media players).
    /// Optional ?quality=1080p — defaults to highest available quality.
    /// </summary>
    [HttpGet("{id:int}/stream")]
    public async Task<IActionResult> Stream(int id, [FromQuery] string? quality)
    {
        var group = await _db.VideoGroups.Include(g => g.Files).FirstOrDefaultAsync(g => g.Id == id);
        if (group is null) return NotFound();

        VideoFile? file = string.IsNullOrEmpty(quality)
            ? group.Files.OrderByDescending(f => ParseQualityNumber(f.Quality)).FirstOrDefault()
            : group.Files.FirstOrDefault(f => f.Quality == quality);

        if (file is null) return NotFound();
        if (!System.IO.File.Exists(file.FilePath)) return NotFound("File not found on disk");

        // PhysicalFileResult(enableRangeProcessing: true) already sets:
        //   Accept-Ranges: bytes          — full response (200)
        //   Content-Length: <file-size>   — full response (200)
        //   Content-Range / Content-Length — partial response (206)
        //
        // Do NOT set Content-Length manually: if we preset the full-file size and
        // ASP.NET also sets the partial size for a 206 response, ExoPlayer receives
        // two conflicting Content-Length headers, considers the stream non-seekable,
        // and all player.seekTo() calls silently have no effect.
        return PhysicalFile(file.FilePath, "video/mp4", enableRangeProcessing: true);
    }

    private static VideoGroupDto ToDto(VideoGroup g, bool isFavorite, int commentCount) => new()
    {
        Id = g.Id,
        Title = g.Title,
        AddedDate = g.AddedDate,
        Files = g.Files
            .OrderByDescending(f => ParseQualityNumber(f.Quality))
            .Select(f => new VideoFileDto { Id = f.Id, Quality = f.Quality, FileSize = f.FileSize, DurationMs = f.DurationMs })
            .ToList(),
        IsFavorite = isFavorite,
        CommentCount = commentCount
    };

    private static int ParseQualityNumber(string quality) =>
        int.TryParse(quality.TrimEnd('p', 'k', 'P', 'K'), out var n) ? n : 0;

    private int? GetUserId()
    {
        var claim = User.FindFirst(ClaimTypes.NameIdentifier)?.Value;
        return int.TryParse(claim, out var id) ? id : null;
    }
}
