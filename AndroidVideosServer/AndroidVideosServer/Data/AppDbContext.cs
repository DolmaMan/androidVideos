using AndroidVideosServer.Models;
using Microsoft.EntityFrameworkCore;

namespace AndroidVideosServer.Data;

public class AppDbContext(DbContextOptions<AppDbContext> options) : DbContext(options)
{
    public DbSet<VideoGroup> VideoGroups => Set<VideoGroup>();
    public DbSet<VideoFile> VideoFiles => Set<VideoFile>();
    public DbSet<User> Users => Set<User>();
    public DbSet<Favorite> Favorites => Set<Favorite>();
    public DbSet<Comment> Comments => Set<Comment>();

    protected override void OnModelCreating(ModelBuilder modelBuilder)
    {
        modelBuilder.Entity<Favorite>()
            .HasIndex(f => new { f.UserId, f.VideoGroupId })
            .IsUnique();

        modelBuilder.Entity<User>()
            .HasIndex(u => u.GoogleId)
            .IsUnique();

        modelBuilder.Entity<VideoFile>()
            .HasIndex(vf => vf.FilePath)
            .IsUnique();

        modelBuilder.Entity<Comment>()
            .HasOne(c => c.User)
            .WithMany(u => u.Comments)
            .OnDelete(DeleteBehavior.Cascade);

        modelBuilder.Entity<Favorite>()
            .HasOne(f => f.User)
            .WithMany(u => u.Favorites)
            .OnDelete(DeleteBehavior.Cascade);
    }
}
