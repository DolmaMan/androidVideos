using System.Buffers.Binary;

namespace AndroidVideosServer.Helpers;

/// <summary>
/// Reads video duration by locating the mvhd box inside the moov atom.
/// Works for any local MP4/MOV file regardless of fast-start status, without
/// external libraries — uses only BinaryPrimitives (part of .NET BCL).
/// </summary>
internal static class Mp4Duration
{
    // FourCC constants
    private const uint MOOV = 0x6D6F6F76u; // moov
    private const uint MVHD = 0x6D766864u; // mvhd (movie header)

    /// <summary>Returns duration in milliseconds, or 0 on failure.</summary>
    public static long GetMs(string filePath)
    {
        try
        {
            using var fs = new FileStream(filePath,
                FileMode.Open, FileAccess.Read, FileShare.Read, 65_536);
            return FindDuration(fs, fs.Length);
        }
        catch { return 0; }
    }

    // ── Step 1: scan top-level atoms for moov ──────────────────────────────

    private static long FindDuration(Stream fs, long limit)
    {
        Span<byte> hdr = stackalloc byte[16];
        long pos = 0;

        while (pos < limit - 8)
        {
            fs.Seek(pos, SeekOrigin.Begin);
            if (fs.Read(hdr[..8]) < 8) break;

            long size = BinaryPrimitives.ReadUInt32BigEndian(hdr);
            uint type = BinaryPrimitives.ReadUInt32BigEndian(hdr[4..]);

            if (size == 1) // 64-bit extended size
            {
                if (fs.Read(hdr[..8]) < 8) break;
                size = (long)BinaryPrimitives.ReadUInt64BigEndian(hdr);
            }
            else if (size == 0) size = limit - pos;
            if (size < 8) break;

            if (type == MOOV)
                return ReadMoov(fs, pos + 8, pos + size);

            pos += size;
        }
        return 0;
    }

    // ── Step 2: scan moov children for mvhd ───────────────────────────────

    private static long ReadMoov(Stream fs, long from, long limit)
    {
        // Load moov into memory (it's metadata, typically a few KB–MB at most)
        int moovDataLen = (int)Math.Min(limit - from, 8 * 1024 * 1024); // cap at 8 MB
        byte[] buf = new byte[moovDataLen];
        fs.Seek(from, SeekOrigin.Begin);
        int read = fs.Read(buf, 0, buf.Length);

        int offset = 0;
        while (offset + 8 <= read)
        {
            long size = BinaryPrimitives.ReadUInt32BigEndian(buf.AsSpan(offset));
            uint type = BinaryPrimitives.ReadUInt32BigEndian(buf.AsSpan(offset + 4));
            int dataStart = offset + 8;

            if (size == 0) size = read - offset;
            if (size < 8 || offset + (int)size > read) break;

            if (type == MVHD)
                return ParseMvhd(buf.AsSpan(dataStart, (int)(offset + size - dataStart)));

            offset += (int)size;
        }
        return 0;
    }

    // ── Step 3: decode mvhd fields ────────────────────────────────────────
    // mvhd layout (ISO 14496-12 §8.2.2):
    //   version  (1 byte) : 0 = 32-bit fields, 1 = 64-bit fields
    //   flags    (3 bytes)
    //   [v0] creation_time (4), modification_time (4), timescale (4), duration (4)
    //   [v1] creation_time (8), modification_time (8), timescale (4), duration (8)

    private static long ParseMvhd(ReadOnlySpan<byte> data)
    {
        if (data.Length < 4) return 0;
        byte version = data[0];

        long timescale, duration;
        if (version == 1)
        {
            if (data.Length < 28) return 0;
            // skip flags(3) + creation(8) + modification(8) = 19 bytes after version
            timescale = BinaryPrimitives.ReadUInt32BigEndian(data[20..]);
            duration  = (long)BinaryPrimitives.ReadUInt64BigEndian(data[24..]);
        }
        else
        {
            if (data.Length < 16) return 0;
            // skip flags(3) + creation(4) + modification(4) = 11 bytes after version
            timescale = BinaryPrimitives.ReadUInt32BigEndian(data[12..]);
            duration  = BinaryPrimitives.ReadUInt32BigEndian(data[16..]);
        }

        if (timescale == 0) return 0;
        return duration * 1000L / timescale;
    }
}
