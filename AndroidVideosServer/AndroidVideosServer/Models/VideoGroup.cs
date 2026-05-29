namespace AndroidVideosServer.Models;

public class VideoGroup
{
    public int Id { get; set; }
    public string Title { get; set; } = string.Empty;
    public DateTime AddedDate { get; set; }

    public ICollection<VideoFile> Files { get; set; } = new List<VideoFile>();
    public ICollection<Comment> Comments { get; set; } = new List<Comment>();
    public ICollection<Favorite> Favorites { get; set; } = new List<Favorite>();
}
