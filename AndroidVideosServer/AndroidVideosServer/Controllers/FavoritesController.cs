using System.Security.Claims;
using AndroidVideosServer.Data;
using AndroidVideosServer.Models;
using Microsoft.AspNetCore.Authorization;
using Microsoft.AspNetCore.Mvc;
using Microsoft.EntityFrameworkCore;

namespace AndroidVideosServer.Controllers;

[ApiController]
[Route("api/favorites")]
[Authorize]
public class FavoritesController : ControllerBase
{
    private readonly AppDbContext _db;

    public FavoritesController(AppDbContext db) => _db = db;

    /// <summary>Add a video group to the current user's favorites.</summary>
    [HttpPost("{videoGroupId:int}")]
    public async Task<IActionResult> Add(int videoGroupId)
    {
        var userId = int.Parse(User.FindFirst(ClaimTypes.NameIdentifier)!.Value);

        if (!await _db.VideoGroups.AnyAsync(g => g.Id == videoGroupId))
            return NotFound();

        var exists = await _db.Favorites.AnyAsync(f => f.UserId == userId && f.VideoGroupId == videoGroupId);
        if (exists) return Conflict(new { error = "Already in favorites" });

        _db.Favorites.Add(new Favorite
        {
            UserId = userId,
            VideoGroupId = videoGroupId,
            AddedDate = DateTime.UtcNow
        });
        await _db.SaveChangesAsync();

        return Ok();
    }

    /// <summary>Remove a video group from the current user's favorites.</summary>
    [HttpDelete("{videoGroupId:int}")]
    public async Task<IActionResult> Remove(int videoGroupId)
    {
        var userId = int.Parse(User.FindFirst(ClaimTypes.NameIdentifier)!.Value);

        var favorite = await _db.Favorites
            .FirstOrDefaultAsync(f => f.UserId == userId && f.VideoGroupId == videoGroupId);
        if (favorite is null) return NotFound();

        _db.Favorites.Remove(favorite);
        await _db.SaveChangesAsync();

        return NoContent();
    }
}
