namespace AndroidVideosServer.DTOs;

public class UserProfileDto
{
    public string Name { get; set; } = string.Empty;
    public string Email { get; set; } = string.Empty;
    public string AvatarUrl { get; set; } = string.Empty;
    public DateTime AuthDate { get; set; }
    public List<VideoGroupDto> Favorites { get; set; } = [];
}
