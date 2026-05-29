namespace AndroidVideosServer.Models;

public class VideoFile
{
    public int Id { get; set; }
    public int VideoGroupId { get; set; }
    public string Quality { get; set; } = string.Empty;
    public string FilePath { get; set; } = string.Empty;
    public long FileSize { get; set; }
    /// <summary>Video duration in milliseconds. Populated by VideoSyncService via TagLib.</summary>
    public long DurationMs { get; set; }

    public VideoGroup VideoGroup { get; set; } = null!;
}
