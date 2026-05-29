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

    /// <summary>Get all comments for a video, newest first.</summary>
    [HttpGet]
    public async Task<IActionResult> GetComments(int videoGroupId)
    {
        if (!await _db.VideoGroups.AnyAsync(g => g.Id == videoGroupId))
            return NotFound();

        var comments = await _db.Comments
            .Include(c => c.User)
            .Where(c => c.VideoGroupId == videoGroupId)
            .OrderByDescending(c => c.CreatedAt)
            .Select(c => new CommentDto
            {
                Id = c.Id,
                Text = c.Text,
                CreatedAt = c.CreatedAt,
                UserName = c.User.Name,
                UserAvatarUrl = c.User.AvatarUrl
            })
            .ToListAsync();

        return Ok(comments);
    }

    /// <summary>Add a comment to a video. Requires authentication.</summary>
    [HttpPost]
    [Authorize]
    public async Task<IActionResult> AddComment(int videoGroupId, [FromBody] AddCommentRequest request)
    {
        if (string.IsNullOrWhiteSpace(request.Text))
            return BadRequest(new { error = "Text is required" });

        if (!await _db.VideoGroups.AnyAsync(g => g.Id == videoGroupId))
            return NotFound();

        var userId = int.Parse(User.FindFirst(ClaimTypes.NameIdentifier)!.Value);
        var user = await _db.Users.FindAsync(userId);
        if (user is null) return Unauthorized();

        var comment = new Comment
        {
            UserId = userId,
            VideoGroupId = videoGroupId,
            Text = request.Text.Trim(),
            CreatedAt = DateTime.UtcNow
        };
        _db.Comments.Add(comment);
        await _db.SaveChangesAsync();

        return Created($"/api/videos/{videoGroupId}/comments/{comment.Id}", new CommentDto
        {
            Id = comment.Id,
            Text = comment.Text,
            CreatedAt = comment.CreatedAt,
            UserName = user.Name,
            UserAvatarUrl = user.AvatarUrl
        });
    }
}

public record AddCommentRequest(string Text);
