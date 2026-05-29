namespace AndroidVideosServer.Models;

public class Comment
{
    public int Id { get; set; }
    public int UserId { get; set; }
    public int VideoGroupId { get; set; }
    public string Text { get; set; } = string.Empty;
    public DateTime CreatedAt { get; set; }

    public User User { get; set; } = null!;
    public VideoGroup VideoGroup { get; set; } = null!;
}
