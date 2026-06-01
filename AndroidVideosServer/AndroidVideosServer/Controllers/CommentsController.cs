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

        var comments = await _db.Comments
            .Include(c => c.User)
            .Where(c => c.VideoGroupId == videoGroupId)
            .OrderByDescending(c => c.CreatedAt)
            .ToListAsync();

        return Ok(comments.Select(ToDto));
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
            ToDto(comment, user));
    }

    // ── Helpers ───────────────────────────────────────────────────────────

    private static CommentDto ToDto(Comment c) =>
        ToDto(c, c.User);

    private static CommentDto ToDto(Comment c, User user) => new()
    {
        Id           = c.Id,
        Text         = c.Text,
        // AppDbContext.UtcConverter marks the value as UTC on read.
        // We just format it; no timezone conversion needed.
        CreatedAt    = c.CreatedAt.ToString("yyyy-MM-ddTHH:mm:ssZ"),
        UserName     = user?.Name     ?? string.Empty,
        UserAvatarUrl = user?.AvatarUrl ?? string.Empty
    };
}

public record AddCommentRequest(string Text);
