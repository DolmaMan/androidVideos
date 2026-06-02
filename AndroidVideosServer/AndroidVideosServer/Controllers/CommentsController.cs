using System.Security.Claims;
using AndroidVideosServer.Data;
using AndroidVideosServer.DTOs;
using AndroidVideosServer.Models;
using Microsoft.AspNetCore.Authorization;
using Microsoft.AspNetCore.Mvc;
using Microsoft.EntityFrameworkCore;

namespace AndroidVideosServer.Controllers;

[ApiController]
[Route("api/videos/{videoGroupId:int}/comments")]
public class CommentsController : ControllerBase
{
    private readonly AppDbContext _db;

    public CommentsController(AppDbContext db) => _db = db;

    /// <summary>Returns all comments for a video group, newest first.</summary>
    [HttpGet]
    public async Task<IActionResult> GetComments(int videoGroupId)
    {
        if (!await _db.VideoGroups.AnyAsync(g => g.Id == videoGroupId))
            return NotFound();

        // Anonymous-type projection keeps all SQL generation inside EF Core —
        // no Include() needed, no risk of lazy-loading after DbContext scope ends,
        // and no lazy IEnumerable<T> being serialized after the action returns.
        var rows = await _db.Comments
            .Where(c => c.VideoGroupId == videoGroupId)
            .OrderByDescending(c => c.CreatedAt)
            .Select(c => new
            {
                c.Id,
                c.Text,
                c.CreatedAt,
                UserName     = c.User == null ? "" : c.User.Name,
                UserAvatarUrl = c.User == null ? "" : c.User.AvatarUrl
            })
            .ToListAsync();

        // Map to DTOs in C# where DateTime.ToString() is allowed
        var dtos = rows.Select(r => new CommentDto
        {
            Id            = r.Id,
            Text          = r.Text,
            CreatedAt     = r.CreatedAt.ToString("yyyy-MM-ddTHH:mm:ssZ"),
            UserName      = r.UserName,
            UserAvatarUrl  = r.UserAvatarUrl
        }).ToList(); // materialise before Ok() so there is no lazy enumeration

        Console.WriteLine($"[Comments] videoGroupId={videoGroupId} → {dtos.Count} comment(s)");
        return Ok(dtos);
    }

    /// <summary>Posts a comment. Requires a valid JWT (Bearer token).</summary>
    [HttpPost]
    [Authorize]
    public async Task<IActionResult> AddComment(
        int videoGroupId, [FromBody] AddCommentRequest request)
    {
        if (string.IsNullOrWhiteSpace(request.Text))
            return BadRequest(new { error = "Text is required" });

        if (request.Text.Length > 1000)
            return BadRequest(new { error = "Text must be ≤ 1000 characters" });

        if (!await _db.VideoGroups.AnyAsync(g => g.Id == videoGroupId))
            return NotFound();

        var userId = int.Parse(User.FindFirst(ClaimTypes.NameIdentifier)!.Value);
        var user   = await _db.Users.FindAsync(userId);
        if (user is null) return Unauthorized();

        var comment = new Comment
        {
            UserId       = userId,
            VideoGroupId = videoGroupId,
            Text         = request.Text.Trim(),
            CreatedAt    = DateTime.UtcNow
        };
        _db.Comments.Add(comment);
        await _db.SaveChangesAsync();

        return Created(
            $"/api/videos/{videoGroupId}/comments/{comment.Id}",
            new CommentDto
            {
                Id            = comment.Id,
                Text          = comment.Text,
                CreatedAt     = comment.CreatedAt.ToString("yyyy-MM-ddTHH:mm:ssZ"),
                UserName      = user.Name,
                UserAvatarUrl  = user.AvatarUrl
            });
    }
}

public record AddCommentRequest(string Text);
