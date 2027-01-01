package com.lumiere.tv;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;

/** Atomic file writer (.new + fsync + rename) so power cuts never corrupt saved state. */
final class Whole {
    private Whole() {}

    static synchronized void write(File f, byte[] d) throws IOException {
        File next = new File(f.getPath() + ".new");
        try {
            try (FileOutputStream o = new FileOutputStream(next)) {
                o.write(d);
                o.getFD().sync();
            }
            if (!next.renameTo(f)) throw new IOException("rename");
        } finally {
            next.delete();
        }
    }
}
