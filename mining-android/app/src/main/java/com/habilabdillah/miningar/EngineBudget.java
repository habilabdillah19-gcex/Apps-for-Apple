package com.habilabdillah.miningar;

/** Budget from Android heap class, not APK size. Import may temporarily hold the old raster and new decode. */
final class EngineBudget {
    static int rasterSide(int heapMiB, boolean lowRam) {
        if (lowRam || heapMiB < 128) return 1024;
        if (heapMiB < 192) return 1536;
        if (heapMiB < 384) return 2048;
        if (heapMiB < 512) return 3072;
        return 4096;
    }
    /** Choose smaller resolution before import when an existing workspace already occupies the heap. */
    static int importSide(int heapMiB, boolean lowRam, long availableBytes) {
        int side = rasterSide(heapMiB, lowRam);
        // JPEG/strip scratch, ARGB array, Bitmap and grayscale intermediate.
        long budget=Math.max(0,availableBytes-24L*1024*1024);
        while(side>512 && (long)side*side*12L>budget)side=side>3072?3072:side>2048?2048:side>1536?1536:side>1024?1024:512;
        return side;
    }
}
