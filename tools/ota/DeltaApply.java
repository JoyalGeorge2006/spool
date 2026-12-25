import com.music.bitchord.data.SpoolDelta;
import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.Locale;

/**
 * Rebuild a target APK from a base APK and an SPDELTA patch, through the app's
 * own decoder, and prove the result byte for byte.
 *
 * The release path needs this before it publishes a patch: a patch the
 * generator believes in but the decoder rejects is worse than no patch at all,
 * because the phone finds out instead of the build. This is the identical
 * decoder the app runs, not a Python imitation of it.
 *
 * Usage: java -Xmx64m -cp CLASSES DeltaApply BASE.apk PATCH.spdelta OUT.apk
 * Prints the target's sha256 and size on success; exits non-zero on any
 * mismatch, leaving no output behind.
 */
public final class DeltaApply {
    public static void main(String[] args) throws Exception {
        if (args.length != 3) {
            System.err.println("usage: DeltaApply BASE PATCH OUT");
            System.exit(2);
        }
        File base = new File(args[0]), patch = new File(args[1]), out = new File(args[2]);
        if (!base.isFile()) throw new IOException("no base: " + base);
        if (!patch.isFile()) throw new IOException("no patch: " + patch);
        long baseSize, targetSize;
        String baseHash, targetHash;
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(new FileInputStream(patch)))) {
            byte[] magic = new byte[8];
            in.readFully(magic);
            if (!Arrays.equals(magic, SpoolDelta.MAGIC)) throw new IOException("not an SPDELTA patch: " + patch);
            baseSize = in.readLong();
            targetSize = in.readLong();
            byte[] bh = new byte[32], th = new byte[32];
            in.readFully(bh);
            in.readFully(th);
            baseHash = hex(bh);
            targetHash = hex(th);
        }
        if (base.length() != baseSize) {
            throw new IOException("base is " + base.length() + " bytes, patch expects " + baseSize);
        }
        SpoolDelta.apply(base, patch, out, baseSize, targetSize, baseHash, targetHash, () -> { });
        if (out.length() != targetSize) {
            out.delete();
            throw new IOException("rebuilt " + out.length() + " bytes, expected " + targetSize);
        }
        String got = SpoolDelta.sha256(out, () -> { });
        if (!got.equalsIgnoreCase(targetHash)) {
            out.delete();
            throw new IOException("rebuilt sha256 " + got + ", expected " + targetHash);
        }
        System.out.println(got + "  " + out.length() + "  " + patch.getName());
    }

    private static String hex(byte[] bytes) {
        StringBuilder out = new StringBuilder();
        for (byte b : bytes) out.append(String.format(Locale.ROOT, "%02x", b & 255));
        return out.toString();
    }
}
