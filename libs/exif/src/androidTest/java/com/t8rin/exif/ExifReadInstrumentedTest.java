package com.t8rin.exif;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.os.ParcelFileDescriptor;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.RandomAccessFile;

@RunWith(AndroidJUnit4.class)
public class ExifReadInstrumentedTest {

    @Test
    public void readsTiffFromPipe() throws IOException {
        ParcelFileDescriptor[] pipe = ParcelFileDescriptor.createPipe();
        try (InputStream input = new ParcelFileDescriptor.AutoCloseInputStream(pipe[0])) {
            try (InputStream asset = InstrumentationRegistry.getInstrumentation().getContext()
                    .getAssets().open("image.tiff");
                 OutputStream output = new ParcelFileDescriptor.AutoCloseOutputStream(pipe[1])) {
                ExifInterfaceUtils.copy(asset, output);
            }
            ExifInterface exif = new ExifInterface(input);
            assertEquals(16, exif.getAttributeInt(ExifInterface.TAG_IMAGE_WIDTH, -1));
            assertEquals(12, exif.getAttributeInt(ExifInterface.TAG_IMAGE_LENGTH, -1));
        }
    }

    @Test
    public void readsTrailingDirectoryWithoutReadingImageData() throws IOException {
        File cache = InstrumentationRegistry.getInstrumentation().getTargetContext().getCacheDir();
        File file = File.createTempFile("exif-offset-", ".tiff", cache);
        int start = 32;
        int directory = 16 * 1024 * 1024;
        try {
            try (RandomAccessFile output = new RandomAccessFile(file, "rw")) {
                output.seek(start);
                output.writeBytes("MM");
                output.writeShort(42);
                output.writeInt(directory);
                output.writeBytes("Artist\0");
                output.seek(start + directory);
                output.writeShort(2);
                output.writeShort(315); // Artist, stored before the directory
                output.writeShort(2);
                output.writeInt(7);
                output.writeInt(8);
                output.writeShort(274); // Orientation
                output.writeShort(3);
                output.writeInt(1);
                output.writeShort(6);
                output.writeShort(0);
                output.writeInt(0);
            }
            try (FileInputStream input = limitedInput(file)) {
                input.getChannel().position(start);
                ExifInterface exif = new ExifInterface(input);
                assertEquals("Artist", exif.getAttribute(ExifInterface.TAG_ARTIST));
                assertEquals(90, exif.getRotationDegrees());
                assertTrue(input.getFD().valid());
            }
        } finally {
            file.delete();
        }
    }

    @Test
    public void readsContainerTagsWithoutCopyingTheWholeFile() throws IOException {
        File cache = InstrumentationRegistry.getInstrumentation().getTargetContext().getCacheDir();
        for (String name : new String[]{"image.heic", "image.avif", "image.jxl", "image.jp2"}) {
            File file = File.createTempFile("exif-container-", name, cache);
            try {
                try (InputStream asset = InstrumentationRegistry.getInstrumentation().getContext()
                        .getAssets().open(name);
                     OutputStream output = new FileOutputStream(file)) {
                    ExifInterfaceUtils.copy(asset, output);
                }
                ExifInterface exif = new ExifInterface(file);
                exif.setAttribute(ExifInterface.TAG_ARTIST, "Artist");
                exif.saveAttributes();
                try (RandomAccessFile output = new RandomAccessFile(file, "rw")) {
                    output.seek(output.length());
                    output.writeInt(1024 * 1024);
                    output.writeBytes("free");
                    output.setLength(output.length() + 1024 * 1024 - 8);
                }
                try (FileInputStream input = limitedInput(file)) {
                    assertEquals(name, "Artist",
                            new ExifInterface(input).getAttribute(ExifInterface.TAG_ARTIST));
                }
            } finally {
                file.delete();
            }
        }
    }

    private static FileInputStream limitedInput(File file) throws IOException {
        return new FileInputStream(file) {
            private int bytesRead;

            @Override
            public int read(byte[] buffer, int offset, int length) throws IOException {
                int count = super.read(buffer, offset, length);
                bytesRead += Math.max(0, count);
                assertTrue("Read " + bytesRead + " bytes", bytesRead < 64 * 1024);
                return count;
            }
        };
    }
}