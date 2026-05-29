using System.IdentityModel.Tokens.Jwt;
using System.Security.Claims;
using System.Text;
using AndroidVideosServer.Data;
using AndroidVideosServer.Models;
using AndroidVideosServer.Services;
using Microsoft.AspNetCore.Mvc;
using Microsoft.EntityFrameworkCore;
using Microsoft.IdentityModel.Tokens;

namespace AndroidVideosServer.Controllers;

[ApiController]
[Route("api/auth")]
public class AuthController : ControllerBase
{
    private readonly AppDbContext _db;
    private readonly IConfiguration _config;
    private readonly FirebaseTokenService _firebase;

    public AuthController(AppDbContext db, IConfiguration config, FirebaseTokenService firebase)
    {
        _db = db;
        _config = config;
        _firebase = firebase;
    }

    /// <summary>
    /// Exchange a Firebase ID token (from Android Google Sign-In) for a server JWT.
    /// The server JWT is used in all subsequent authenticated requests as: Authorization: Bearer {token}
    /// </summary>
    [HttpPost("firebase")]
    public async Task<IActionResult> FirebaseSignIn([FromBody] FirebaseAuthRequest request)
    {
        var principal = await _firebase.VerifyAsync(request.IdToken);
        if (principal is null)
            return Unauthorized(new { error = "Invalid or expired Firebase token" });

        var uid = principal.FindFirst(ClaimTypes.NameIdentifier)?.Value
               ?? principal.FindFirst("sub")?.Value;
        var name = principal.FindFirst(ClaimTypes.Name)?.Value
                ?? principal.FindFirst("name")?.Value
                ?? string.Empty;
        var email = principal.FindFirst(ClaimTypes.Email)?.Value
                 ?? principal.FindFirst("email")?.Value
                 ?? string.Empty;
        var picture = principal.FindFirst("picture")?.Value ?? string.Empty;

        if (string.IsNullOrEmpty(uid))
            return Unauthorized(new { error = "UID not found in token" });

        var user = await _db.Users.FirstOrDefaultAsync(u => u.GoogleId == uid);
        if (user is null)
        {
            user = new User
            {
                GoogleId = uid,
                Name = name,
                Email = email,
                AvatarUrl = picture,
                AuthDate = DateTime.UtcNow
            };
            _db.Users.Add(user);
        }
        else
        {
            if (!string.IsNullOrEmpty(name)) user.Name = name;
            if (!string.IsNullOrEmpty(email)) user.Email = email;
            if (!string.IsNullOrEmpty(picture)) user.AvatarUrl = picture;
        }

        await _db.SaveChangesAsync();

        return Ok(new
        {
            token = GenerateJwt(user),
            user = new { user.Id, user.Name, user.Email, user.AvatarUrl, user.AuthDate }
        });
    }

    private string GenerateJwt(User user)
    {
        var section = _config.GetSection("Jwt");
        var key = new SymmetricSecurityKey(Encoding.UTF8.GetBytes(section["Key"]!));
        var creds = new SigningCredentials(key, SecurityAlgorithms.HmacSha256);
        var expiry = DateTime.UtcNow.AddDays(int.TryParse(section["ExpiryDays"], out var d) ? d : 30);

        var token = new JwtSecurityToken(
            issuer: section["Issuer"],
            audience: section["Audience"],
            claims:
            [
                new Claim(ClaimTypes.NameIdentifier, user.Id.ToString()),
                new Claim(ClaimTypes.Name, user.Name),
                new Claim(ClaimTypes.Email, user.Email)
            ],
            expires: expiry,
            signingCredentials: creds
        );

        return new JwtSecurityTokenHandler().WriteToken(token);
    }
}

public record FirebaseAuthRequest(string IdToken);
