namespace AndroidVideosServer.DTOs;

public class VideoFileDto
{
    public int Id { get; set; }
    public string Quality { get; set; } = string.Empty;
    public long FileSize { get; set; }
    /// <summary>Duration in milliseconds. Use this on the client to seed the seekbar
    /// immediately without waiting for ExoPlayer to parse the moov atom.</summary>
    public long DurationMs { get; set; }
}
