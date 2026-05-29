namespace AndroidVideosServer.Models;

public class Favorite
{
    public int Id { get; set; }
    public int UserId { get; set; }
    public int VideoGroupId { get; set; }
    public DateTime AddedDate { get; set; }

    public User User { get; set; } = null!;
    public VideoGroup VideoGroup { get; set; } = null!;
}
