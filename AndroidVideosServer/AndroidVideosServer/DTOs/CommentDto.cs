namespace AndroidVideosServer.DTOs;

public class CommentDto
{
    public int Id { get; set; }
    public string Text { get; set; } = string.Empty;
    /// <summary>UTC timestamp in ISO 8601 format ("yyyy-MM-ddTHH:mm:ssZ").
    /// Explicit string avoids DateTime.Kind being stripped by SQLite/EF.</summary>
    public string CreatedAt { get; set; } = string.Empty;
    public string UserName { get; set; } = string.Empty;
    public string UserAvatarUrl { get; set; } = string.Empty;
}
