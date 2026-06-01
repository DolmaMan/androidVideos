using System.Text;
using AndroidVideosServer.Data;
using AndroidVideosServer.Services;
using Microsoft.AspNetCore.Authentication.JwtBearer;
using Microsoft.EntityFrameworkCore;
using Microsoft.IdentityModel.Tokens;

var builder = WebApplication.CreateBuilder(args);

builder.Services.AddControllers();
builder.Services.AddOpenApi();

builder.Services.AddDbContext<AppDbContext>(opt =>
    opt.UseSqlite(builder.Configuration.GetConnectionString("Default")));

var jwtSection = builder.Configuration.GetSection("Jwt");
var jwtKey = Encoding.UTF8.GetBytes(jwtSection["Key"]!);
builder.Services.AddAuthentication(JwtBearerDefaults.AuthenticationScheme)
    .AddJwtBearer(opt =>
    {
        opt.TokenValidationParameters = new TokenValidationParameters
        {
            ValidateIssuer = true,
            ValidateAudience = true,
            ValidateLifetime = true,
            ValidateIssuerSigningKey = true,
            ValidIssuer = jwtSection["Issuer"],
            ValidAudience = jwtSection["Audience"],
            IssuerSigningKey = new SymmetricSecurityKey(jwtKey)
        };
    });
builder.Services.AddAuthorization();

builder.Services.AddCors(opt =>
    opt.AddDefaultPolicy(p => p.AllowAnyOrigin().AllowAnyHeader().AllowAnyMethod()));

builder.Services.AddMemoryCache();
builder.Services.AddHttpClient();
builder.Services.AddSingleton<FirebaseTokenService>();
builder.Services.AddScoped<VideoSyncService>();

var app = builder.Build();

using (var scope = app.Services.CreateScope())
{
    var db = scope.ServiceProvider.GetRequiredService<AppDbContext>();
    // Smart init: only wipe the DB when the schema is outdated (missing columns).
    // This preserves comments, users and favorites across normal restarts.
    db.Database.EnsureCreated();
    try
    {
        // Probe for DurationMs — added when we last changed the schema.
        // If the column is missing we get a SqliteException here.
        db.Database.ExecuteSqlRaw("SELECT DurationMs FROM VideoFiles LIMIT 1");
    }
    catch
    {
        // Schema is outdated — one-time wipe then recreate with current schema.
        db.Database.EnsureDeleted();
        db.Database.EnsureCreated();
    }
    var sync = scope.ServiceProvider.GetRequiredService<VideoSyncService>();
    await sync.SyncAsync();
}

if (app.Environment.IsDevelopment())
    app.MapOpenApi();

app.UseCors();
app.UseAuthentication();
app.UseAuthorization();
app.MapControllers();

app.Run();
