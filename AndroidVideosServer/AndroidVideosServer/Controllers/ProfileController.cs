using System.Security.Claims;
using AndroidVideosServer.Data;
using AndroidVideosServer.DTOs;
using Microsoft.AspNetCore.Authorization;
using Microsoft.AspNetCore.Mvc;
using Microsoft.EntityFrameworkCore;

namespace AndroidVideosServer.Controllers;

[ApiController]
[Route("api/profile")]
[Authorize]
public class ProfileController : ControllerBase
{
    private readonly AppDbContext _db;

    public ProfileController(AppDbContext db) => _db = db;

    /// <summary>Get the authenticated user's profile and their favorited videos.</summary>
    [HttpGet]
    public async Task<IActionResult> GetProfile()
    {
        var userId = int.Parse(User.FindFirst(ClaimTypes.NameIdentifier)!.Value);

        var user = await _db.Users
            .Include(u => u.Favorites)
                .ThenInclude(f => f.VideoGroup)
                    .ThenInclude(g => g.Files)
            .FirstOrDefaultAsync(u => u.Id == userId);

        if (user is null) return Unauthorized();

        var favoriteGroupIds = user.Favorites.Select(f => f.VideoGroupId).ToList();
        var commentCounts = await _db.Comments
            .Where(c => favoriteGroupIds.Contains(c.VideoGroupId))
            .GroupBy(c => c.VideoGroupId)
            .Select(g => new { g.Key, Count = g.Count() })
            .ToDictionaryAsync(x => x.Key, x => x.Count);

        return Ok(new UserProfileDto
        {
            Name = user.Name,
            Email = user.Email,
            AvatarUrl = user.AvatarUrl,
            AuthDate = user.AuthDate,
            Favorites = user.Favorites
                .OrderByDescending(f => f.AddedDate)
                .Select(f => new VideoGroupDto
                {
                    Id = f.VideoGroup.Id,
                    Title = f.VideoGroup.Title,
                    AddedDate = f.VideoGroup.AddedDate,
                    Files = f.VideoGroup.Files
                        .OrderByDescending(vf => ParseQualityNumber(vf.Quality))
                        .Select(vf => new VideoFileDto
                        {
                            Id = vf.Id,
                            Quality = vf.Quality,
                            FileSize = vf.FileSize
                        })
                        .ToList(),
                    IsFavorite = true,
                    CommentCount = commentCounts.GetValueOrDefault(f.VideoGroupId)
                })
                .ToList()
        });
    }

    private static int ParseQualityNumber(string quality) =>
        int.TryParse(quality.TrimEnd('p', 'k', 'P', 'K'), out var n) ? n : 0;
}
