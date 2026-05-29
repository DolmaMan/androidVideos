namespace AndroidVideosServer.DTOs;

public class VideoGroupDto
{
    public int Id { get; set; }
    public string Title { get; set; } = string.Empty;
    public DateTime AddedDate { get; set; }
    public List<VideoFileDto> Files { get; set; } = [];
    public bool IsFavorite { get; set; }
    public int CommentCount { get; set; }
}
