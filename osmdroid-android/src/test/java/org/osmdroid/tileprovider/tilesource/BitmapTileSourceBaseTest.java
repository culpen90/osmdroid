package org.osmdroid.tileprovider.tilesource;

import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.os.Build;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.osmdroid.tileprovider.BitmapPool;
import org.osmdroid.tileprovider.ReusableBitmapDrawable;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.util.ReflectionHelpers;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;

@RunWith(RobolectricTestRunner.class)
@Config(manifest = Config.NONE)
public class BitmapTileSourceBaseTest {

    @Rule
    public final TemporaryFolder mTemporaryFolder = new TemporaryFolder();

    private XYTileSource mTileSource;
    private byte[] mOpaquePng;
    private byte[] mTransparentPng;

    @Before
    public void setUp() {
        BitmapPool.getInstance().clearBitmapPool();
        mTileSource = new XYTileSource("test", 0, 1, 16, ".png",
                new String[]{"https://example.test/"});
        mOpaquePng = createPng(Color.BLUE);
        mTransparentPng = createTransparentPng();
    }

    @After
    public void tearDown() {
        BitmapPool.getInstance().clearBitmapPool();
    }

    @Test
    public void testDefaultBitmapConfigPreservesAlpha() {
        assertEquals(Bitmap.Config.ARGB_8888, mTileSource.getBitmapConfig());
    }

    @Test
    public void testDefaultStreamDecodePreservesTransparency() throws Exception {
        final Bitmap bitmap = getBitmap(mTileSource.getDrawable(
                new ByteArrayInputStream(mTransparentPng)));

        assertEquals(Bitmap.Config.ARGB_8888, bitmap.getConfig());
        assertEquals(0, Color.alpha(bitmap.getPixel(0, 0)));
        assertEquals(128, Color.alpha(bitmap.getPixel(1, 1)));
        bitmap.recycle();
    }

    @Test
    public void testRgb565StreamDecode() throws Exception {
        mTileSource.setBitmapConfig(Bitmap.Config.RGB_565);

        final Bitmap bitmap = getBitmap(mTileSource.getDrawable(
                new ByteArrayInputStream(mOpaquePng)));

        assertEquals(Bitmap.Config.RGB_565, bitmap.getConfig());
        assertFalse(bitmap.hasAlpha());
        assertEquals(bitmap.getWidth() * bitmap.getHeight() * 2, bitmap.getByteCount());
        bitmap.recycle();
    }

    @Test
    public void testRgb565FileDecode() throws Exception {
        mTileSource.setBitmapConfig(Bitmap.Config.RGB_565);
        final File file = mTemporaryFolder.newFile("tile.png");
        final FileOutputStream outputStream = new FileOutputStream(file);
        outputStream.write(mOpaquePng);
        outputStream.close();

        final Bitmap bitmap = getBitmap(mTileSource.getDrawable(file.getAbsolutePath()));

        assertEquals(Bitmap.Config.RGB_565, bitmap.getConfig());
        assertEquals(bitmap.getWidth() * bitmap.getHeight() * 2, bitmap.getByteCount());
        bitmap.recycle();
    }

    @Test
    @Config(sdk = 19) // Robolectric 4.11 does not provide an API 15 runtime.
    public void testApi15Rgb565FileDecodeUsesPlatformDefaultConfig() throws Exception {
        mTileSource.setBitmapConfig(Bitmap.Config.RGB_565);
        final File file = mTemporaryFolder.newFile("api15-tile.png");
        final FileOutputStream outputStream = new FileOutputStream(file);
        outputStream.write(mOpaquePng);
        outputStream.close();

        final int sdkInt = Build.VERSION.SDK_INT;
        try {
            ReflectionHelpers.setStaticField(Build.VERSION.class, "SDK_INT",
                    Build.VERSION_CODES.ICE_CREAM_SANDWICH_MR1);

            final Bitmap bitmap = getBitmap(mTileSource.getDrawable(file.getAbsolutePath()));

            assertEquals(Bitmap.Config.ARGB_8888, bitmap.getConfig());
            bitmap.recycle();
        } finally {
            ReflectionHelpers.setStaticField(Build.VERSION.class, "SDK_INT", sdkInt);
        }
    }

    @Test
    public void testMixedConfigPoolIsUsedByDecoders() throws Exception {
        final Bitmap argbBitmap = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888);
        final Bitmap rgbBitmap = Bitmap.createBitmap(16, 16, Bitmap.Config.RGB_565);
        final BitmapPool bitmapPool = BitmapPool.getInstance();
        bitmapPool.returnDrawableToPool(new ReusableBitmapDrawable(argbBitmap));
        bitmapPool.returnDrawableToPool(new ReusableBitmapDrawable(rgbBitmap));
        try {
            mTileSource.setBitmapConfig(Bitmap.Config.RGB_565);
            final Bitmap decodedRgbBitmap = getBitmap(mTileSource.getDrawable(
                    new ByteArrayInputStream(mOpaquePng)));
            assertEquals(Bitmap.Config.RGB_565, decodedRgbBitmap.getConfig());

            mTileSource.setBitmapConfig(Bitmap.Config.ARGB_8888);
            final Bitmap decodedArgbBitmap = getBitmap(mTileSource.getDrawable(
                    new ByteArrayInputStream(mTransparentPng)));
            assertEquals(Bitmap.Config.ARGB_8888, decodedArgbBitmap.getConfig());
            assertEquals(0, Color.alpha(decodedArgbBitmap.getPixel(0, 0)));
            assertEquals(128, Color.alpha(decodedArgbBitmap.getPixel(1, 1)));
            recycle(decodedRgbBitmap);
            recycle(decodedArgbBitmap);
        } finally {
            recycle(argbBitmap);
            recycle(rgbBitmap);
        }
    }

    @Test(expected = IllegalArgumentException.class)
    public void testUnsupportedBitmapConfigIsRejected() {
        mTileSource.setBitmapConfig(Bitmap.Config.ALPHA_8);
    }

    private byte[] createPng(final int pColor) {
        final Bitmap bitmap = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888);
        bitmap.eraseColor(pColor);
        return compressPng(bitmap);
    }

    private byte[] createTransparentPng() {
        final Bitmap bitmap = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888);
        bitmap.eraseColor(Color.TRANSPARENT);
        bitmap.setPixel(1, 1, Color.argb(128, 0, 0, 255));
        return compressPng(bitmap);
    }

    private byte[] compressPng(final Bitmap pBitmap) {
        final ByteArrayOutputStream outputStream = new ByteArrayOutputStream();
        pBitmap.compress(Bitmap.CompressFormat.PNG, 100, outputStream);
        pBitmap.recycle();
        return outputStream.toByteArray();
    }

    private Bitmap getBitmap(final Drawable pDrawable) {
        assertNotNull(pDrawable);
        return ((BitmapDrawable) pDrawable).getBitmap();
    }

    private void recycle(final Bitmap pBitmap) {
        if (!pBitmap.isRecycled()) {
            pBitmap.recycle();
        }
    }
}
