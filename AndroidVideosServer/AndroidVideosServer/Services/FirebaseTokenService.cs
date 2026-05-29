using System.IdentityModel.Tokens.Jwt;
using System.Security.Claims;
using Microsoft.Extensions.Caching.Memory;
using Microsoft.IdentityModel.Tokens;

namespace AndroidVideosServer.Services;

/// <summary>
/// Verifies Firebase ID tokens by fetching Firebase's public JWKS and validating the JWT.
/// No service account or Google Cloud credentials required — only Firebase:ProjectId in config.
/// Keys are cached for 1 hour (Firebase rotates them less frequently).
/// </summary>
public class FirebaseTokenService
{
    private readonly IMemoryCache _cache;
    private readonly HttpClient _httpClient;
    private readonly string _projectId;

    private const string JwksUri =
        "https://www.googleapis.com/service_accounts/v1/jwk/securetoken@system.gserviceaccount.com";

    public FirebaseTokenService(IMemoryCache cache, IHttpClientFactory httpClientFactory, IConfiguration config)
    {
        _cache = cache;
        _httpClient = httpClientFactory.CreateClient();
        _projectId = config["Firebase:ProjectId"]
            ?? throw new InvalidOperationException("Firebase:ProjectId is not configured in appsettings.json");
    }

    public async Task<ClaimsPrincipal?> VerifyAsync(string idToken)
    {
        var keys = await GetPublicKeysAsync();
        var handler = new JwtSecurityTokenHandler();
        var validationParams = new TokenValidationParameters
        {
            ValidIssuer = $"https://securetoken.google.com/{_projectId}",
            ValidAudience = _projectId,
            IssuerSigningKeys = keys,
            ValidateLifetime = true,
            ValidateIssuerSigningKey = true
        };

        try
        {
            return handler.ValidateToken(idToken, validationParams, out _);
        }
        catch
        {
            return null;
        }
    }

    private async Task<IEnumerable<SecurityKey>> GetPublicKeysAsync()
    {
        return await _cache.GetOrCreateAsync<IEnumerable<SecurityKey>>("firebase_jwks", async entry =>
        {
            entry.AbsoluteExpirationRelativeToNow = TimeSpan.FromHours(1);
            var json = await _httpClient.GetStringAsync(JwksUri);
            return new JsonWebKeySet(json).Keys;
        }) ?? [];
    }
}
