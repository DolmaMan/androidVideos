using AndroidVideosServer.Models;
using Microsoft.EntityFrameworkCore;
using Microsoft.EntityFrameworkCore.Storage.ValueConversion;

namespace AndroidVideosServer.Data;

public class AppDbContext(DbContextOptions<AppDbContext> options) : DbContext(options)
{
    public DbSet<VideoGroup> VideoGroups => Set<VideoGroup>();
    public DbSet<VideoFile>  VideoFiles  => Set<VideoFile>();
    public DbSet<User>       Users       => Set<User>();
    public DbSet<Favorite>   Favorites   => Set<Favorite>();
    public DbSet<Comment>    Comments    => Set<Comment>();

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

        // ── UTC fix ──────────────────────────────────────────────────────────
        // SQLite stores DateTime as plain text, stripping the Kind flag.
        // This converter marks every DateTime read from SQLite as UTC so that
        // TimeZone conversions elsewhere (ToUniversalTime, DateTimeOffset etc.)
        // work correctly regardless of the server's local timezone.
        var utcConverter = new ValueConverter<DateTime, DateTime>(
            write => write,
            read  => DateTime.SpecifyKind(read, DateTimeKind.Utc));

        foreach (var entity in modelBuilder.Model.GetEntityTypes())
        foreach (var property in entity.GetProperties().Where(p => p.ClrType == typeof(DateTime)))
            property.SetValueConverter(utcConverter);
    }
}
