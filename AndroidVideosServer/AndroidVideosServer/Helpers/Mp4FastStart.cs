using System.Buffers.Binary;

namespace AndroidVideosServer.Helpers;

/// <summary>
/// Pure-C# MP4 fast-start converter.
///
/// A "fast-start" MP4 has its moov atom BEFORE the mdat atom, so media
/// players can read codec info, duration and the seek table from the very
/// first bytes of the file — without issuing an extra HTTP range request
/// to read the end of the file.
///
/// Algorithm
/// ─────────
/// 1. Parse the top-level atom list.
/// 2. If moov already precedes mdat → nothing to do.
/// 3. Read moov into RAM; patch every stco/co64 chunk-offset entry by
///    adding moov.Size (the amount by which mdat will shift right).
/// 4. Write new file:  ftyp → moov* → everything-else (mdat, free …)
/// 5. Replace original file atomically.
/// </summary>
internal static class Mp4FastStart
{
    // ── Box type constants (big-endian FourCC as uint) ─────────────────────
    private const uint FTYP = 0x66747970u;
    private const uint MOOV = 0x6D6F6F76u;
    private const uint MDAT = 0x6D646174u;
    private const uint STCO = 0x7374636Fu; // 32-bit chunk offsets
    private const uint CO64 = 0x636F3634u; // 64-bit chunk offsets

    // Container boxes – we recurse into these to find stco/co64
    private static readonly HashSet<uint> Containers =
    [
        0x6D6F6F76u, // moov
        0x7472616Bu, // trak
        0x6D646961u, // mdia
        0x6D696E66u, // minf
        0x7374626Cu, // stbl
        0x75647461u, // udta
        0x6D657461u, // meta
        0x65647473u, // edts
        0x696C7374u, // ilst
        0x77617665u, // wave
    ];

    // ── Public API ────────────────────────────────────────────────────────

    /// <summary>
    /// Ensures the file is in fast-start format; modifies it in-place if needed.
    /// Returns true if the file was converted, false if already fast-start or on error.
    /// </summary>
    public static bool EnsureFastStart(string filePath)
    {
        try   { return DoConvert(filePath); }
        catch (Exception ex)
        {
            Console.Error.WriteLine($"[FastStart] SKIP {Path.GetFileName(filePath)}: {ex.Message}");
            return false;
        }
    }

    // ── Implementation ────────────────────────────────────────────────────

    private static bool DoConvert(string filePath)
    {
        // ── Step 1: read top-level atom inventory ─────────────────────────
        List<(long Start, long Size, uint Type)> atoms;
        using (var fs = OpenRead(filePath))
            atoms = ReadAtoms(fs, 0, fs.Length);

        var ftyp = FindFirst(atoms, FTYP);
        var moov = FindFirst(atoms, MOOV);
        var mdat = FindFirst(atoms, MDAT);

        if (moov is null || mdat is null) return false;

        // ── Step 2: check if already fast-start ───────────────────────────
        long moovExpected = ftyp is null ? 0 : ftyp.Value.Start + ftyp.Value.Size;
        if (moov.Value.Start <= moovExpected + 8) return false; // already OK

        // ── Step 3: load moov into RAM and patch chunk offsets ────────────
        if (moov.Value.Size > 256_000_000L) // safety: skip huge moov (> 256 MB)
        {
            Console.Error.WriteLine($"[FastStart] SKIP {Path.GetFileName(filePath)}: moov > 256 MB");
            return false;
        }

        byte[] moovBuf = new byte[moov.Value.Size];
        using (var fs = OpenRead(filePath))
        {
            fs.Seek(moov.Value.Start, SeekOrigin.Begin);
            fs.ReadExactly(moovBuf);
        }

        // Delta = how much mdat shifts right = moov.Size.
        // Proof: every non-ftyp, non-moov atom written before mdat in the new
        // layout is exactly the same set that was there in the original, shifted
        // uniformly by moov.Size.  So Δ = moov.Size regardless of free/skip boxes.
        PatchOffsets(moovBuf, 8, moovBuf.Length, (long)moov.Value.Size);

        // ── Step 4: write new file ────────────────────────────────────────
        string tmp = filePath + ".__fstmp__";
        try
        {
            using (var output = File.Create(tmp))
            using (var input  = OpenRead(filePath))
            {
                if (ftyp is not null)
                    CopyRange(input, output, ftyp.Value.Start, ftyp.Value.Size);

                output.Write(moovBuf);

                foreach (var (start, size, type) in atoms)
                    if (type != FTYP && type != MOOV)
                        CopyRange(input, output, start, size);
            }
            File.Move(tmp, filePath, overwrite: true);
            Console.WriteLine($"[FastStart] Converted: {Path.GetFileName(filePath)}");
            return true;
        }
        catch
        {
            try { File.Delete(tmp); } catch { /* ignore */ }
            throw;
        }
    }

    // ── Atom parsing ──────────────────────────────────────────────────────

    private static List<(long Start, long Size, uint Type)> ReadAtoms(Stream fs, long from, long limit)
    {
        var list = new List<(long, long, uint)>();
        Span<byte> hdr = stackalloc byte[16];
        fs.Seek(from, SeekOrigin.Begin);

        while (fs.Position < limit - 8)
        {
            long start = fs.Position;
            if (fs.Read(hdr[..8]) < 8) break;

            long  size = BinaryPrimitives.ReadUInt32BigEndian(hdr);
            uint  type = BinaryPrimitives.ReadUInt32BigEndian(hdr[4..]);

            if (size == 1) // 64-bit extended size in next 8 bytes
            {
                if (fs.Read(hdr[..8]) < 8) break;
                size = (long)BinaryPrimitives.ReadUInt64BigEndian(hdr);
            }
            else if (size == 0) // atom extends to end of file
            {
                size = limit - start;
            }

            if (size < 8) break;
            list.Add((start, size, type));
            fs.Seek(start + size, SeekOrigin.Begin);
        }
        return list;
    }

    // ── stco/co64 patching (recursive) ────────────────────────────────────

    private static void PatchOffsets(byte[] buf, int offset, int end, long delta)
    {
        while (offset + 8 <= end)
        {
            long size = BinaryPrimitives.ReadUInt32BigEndian(buf.AsSpan(offset));
            uint type = BinaryPrimitives.ReadUInt32BigEndian(buf.AsSpan(offset + 4));
            int  data = offset + 8;

            if (size == 1 && offset + 16 <= end) // extended size
            {
                size = (long)BinaryPrimitives.ReadUInt64BigEndian(buf.AsSpan(offset + 8));
                data = offset + 16;
            }
            else if (size == 0)
            {
                size = end - offset;
            }

            if (size < 8 || (long)offset + size > end) break;
            int boxEnd = (int)(offset + size);

            if (type == STCO)
            {
                // fullbox: version(1) + flags(3) = 4 bytes; entry_count(4)
                int count = (int)BinaryPrimitives.ReadUInt32BigEndian(buf.AsSpan(data + 4));
                for (int i = 0; i < count; i++)
                {
                    int p = data + 8 + i * 4;
                    if (p + 4 > boxEnd) break;
                    uint old = BinaryPrimitives.ReadUInt32BigEndian(buf.AsSpan(p));
                    BinaryPrimitives.WriteUInt32BigEndian(buf.AsSpan(p), (uint)(old + delta));
                }
            }
            else if (type == CO64)
            {
                int count = (int)BinaryPrimitives.ReadUInt32BigEndian(buf.AsSpan(data + 4));
                for (int i = 0; i < count; i++)
                {
                    int p = data + 8 + i * 8;
                    if (p + 8 > boxEnd) break;
                    ulong old = BinaryPrimitives.ReadUInt64BigEndian(buf.AsSpan(p));
                    BinaryPrimitives.WriteUInt64BigEndian(buf.AsSpan(p), old + (ulong)delta);
                }
            }
            else if (Containers.Contains(type))
            {
                PatchOffsets(buf, data, boxEnd, delta);
            }

            offset = boxEnd;
        }
    }

    // ── Helpers ───────────────────────────────────────────────────────────

    private static void CopyRange(Stream src, Stream dst, long start, long size)
    {
        src.Seek(start, SeekOrigin.Begin);
        var buf = new byte[81_920]; // 80 KB chunks
        long rem = size;
        while (rem > 0)
        {
            int n = src.Read(buf, 0, (int)Math.Min(buf.Length, rem));
            if (n == 0) break;
            dst.Write(buf, 0, n);
            rem -= n;
        }
    }

    private static FileStream OpenRead(string p) =>
        new(p, FileMode.Open, FileAccess.Read, FileShare.Read, 81_920);

    private static (long Start, long Size, uint Type)?
        FindFirst(List<(long Start, long Size, uint Type)> atoms, uint type) =>
        atoms.Cast<(long Start, long Size, uint Type)?>()
             .FirstOrDefault(a => a!.Value.Type == type);
}
