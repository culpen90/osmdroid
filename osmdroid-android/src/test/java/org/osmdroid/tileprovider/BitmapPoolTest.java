package org.osmdroid.tileprovider;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.osmdroid.tileprovider.modules.MapTileApproximater;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;

@RunWith(RobolectricTestRunner.class)
@Config(manifest = Config.NONE)
public class BitmapPoolTest {

    private final BitmapPool mBitmapPool = BitmapPool.getInstance();
    private Bitmap mArgbBitmap;
    private Bitmap mRgbBitmap;

    @Before
    public void setUp() {
        mBitmapPool.clearBitmapPool();
        mArgbBitmap = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888);
        mRgbBitmap = Bitmap.createBitmap(32, 32, Bitmap.Config.RGB_565);
    }

    @After
    public void tearDown() {
        mBitmapPool.clearBitmapPool();
        recycle(mArgbBitmap);
        recycle(mRgbBitmap);
    }

    @Test
    public void testPoolSeparatesBitmapConfigs() {
        returnToPool(mRgbBitmap);
        returnToPool(mArgbBitmap);

        final BitmapFactory.Options argbOptions = new BitmapFactory.Options();
        mBitmapPool.applyReusableOptions(argbOptions, 32, 32, Bitmap.Config.ARGB_8888);
        assertEquals(Bitmap.Config.ARGB_8888, argbOptions.inPreferredConfig);
        assertSame(mArgbBitmap, argbOptions.inBitmap);

        final BitmapFactory.Options rgbOptions = new BitmapFactory.Options();
        mBitmapPool.applyReusableOptions(rgbOptions, 32, 32, Bitmap.Config.RGB_565);
        assertEquals(Bitmap.Config.RGB_565, rgbOptions.inPreferredConfig);
        assertSame(mRgbBitmap, rgbOptions.inBitmap);
    }

    @Test
    public void testPoolSeparatesBitmapConfigsInReverseOrder() {
        returnToPool(mArgbBitmap);
        returnToPool(mRgbBitmap);

        final BitmapFactory.Options rgbOptions = new BitmapFactory.Options();
        mBitmapPool.applyReusableOptions(rgbOptions, 32, 32, Bitmap.Config.RGB_565);
        assertSame(mRgbBitmap, rgbOptions.inBitmap);

        final BitmapFactory.Options argbOptions = new BitmapFactory.Options();
        mBitmapPool.applyReusableOptions(argbOptions, 32, 32, Bitmap.Config.ARGB_8888);
        assertSame(mArgbBitmap, argbOptions.inBitmap);
    }

    @Test
    public void testDefaultReusableOptionsDoNotConsumeRgbBitmap() {
        returnToPool(mRgbBitmap);

        final BitmapFactory.Options defaultOptions = new BitmapFactory.Options();
        mBitmapPool.applyReusableOptions(defaultOptions, 32, 32);
        assertEquals(Bitmap.Config.ARGB_8888, defaultOptions.inPreferredConfig);
        assertNull(defaultOptions.inBitmap);
        assertNull(mBitmapPool.obtainSizedBitmapFromPool(32, 32));

        assertSame(mRgbBitmap, mBitmapPool.obtainSizedBitmapFromPool(
                32, 32, Bitmap.Config.RGB_565));
    }

    @Test
    public void testReusableOptionsPreserveCallerConfig() {
        returnToPool(mRgbBitmap);
        final BitmapFactory.Options options = new BitmapFactory.Options();
        options.inPreferredConfig = Bitmap.Config.RGB_565;

        mBitmapPool.applyReusableOptions(options, 32, 32);

        assertEquals(Bitmap.Config.RGB_565, options.inPreferredConfig);
        assertSame(mRgbBitmap, options.inBitmap);
    }

    @Test
    public void testReusableOptionsPreserveOtherMutableConfig() {
        final BitmapFactory.Options options = new BitmapFactory.Options();
        options.inPreferredConfig = Bitmap.Config.ALPHA_8;

        mBitmapPool.applyReusableOptions(options, 32, 32);

        assertEquals(Bitmap.Config.ALPHA_8, options.inPreferredConfig);
        assertNull(options.inBitmap);
    }

    @Test(expected = IllegalArgumentException.class)
    @Config(sdk = 28)
    public void testReusableOptionsRejectHardwareConfig() {
        final BitmapFactory.Options options = new BitmapFactory.Options();
        mBitmapPool.applyReusableOptions(options, 32, 32, Bitmap.Config.HARDWARE);
    }

    @Test
    public void testApproximaterDoesNotConsumeRgbBitmap() {
        returnToPool(mRgbBitmap);

        final Bitmap approximatedBitmap = MapTileApproximater.getTileBitmap(32);

        assertEquals(Bitmap.Config.ARGB_8888, approximatedBitmap.getConfig());
        assertSame(mRgbBitmap, mBitmapPool.obtainSizedBitmapFromPool(
                32, 32, Bitmap.Config.RGB_565));
        recycle(approximatedBitmap);
    }

    @Test
    public void testApproximaterClearsReusedArgbBitmap() {
        mArgbBitmap.eraseColor(Color.RED);
        returnToPool(mArgbBitmap);

        final Bitmap approximatedBitmap = MapTileApproximater.getTileBitmap(32);

        assertSame(mArgbBitmap, approximatedBitmap);
        assertEquals(0, Color.alpha(approximatedBitmap.getPixel(0, 0)));
    }

    private void returnToPool(final Bitmap pBitmap) {
        mBitmapPool.returnDrawableToPool(new ReusableBitmapDrawable(pBitmap));
    }

    private void recycle(final Bitmap pBitmap) {
        if (pBitmap != null && !pBitmap.isRecycled()) {
            pBitmap.recycle();
        }
    }
}
