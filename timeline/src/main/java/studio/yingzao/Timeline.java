package studio.yingzao;

public final class Timeline {
    public static final int FPS = 24, MAX_IMAGES = 12;
    public final int images, frames, perImage;
    public Timeline(int count, int seconds) {
        if (count < 1 || count > MAX_IMAGES || seconds < 1 || seconds > 5)
            throw new IllegalArgumentException("请选择 1–12 张图，每张 1–5 秒");
        images = count;
        perImage = FPS * seconds;
        frames = count * perImage;
    }
    private void check(int frame) {
        if (frame < 0 || frame >= frames) throw new IndexOutOfBoundsException();
    }
    public long us(int frame) { check(frame); return frame * 1000000L / FPS; }
    public int image(int frame) { check(frame); return frame / perImage; }
    public int caption(int frame, int lines) {
        check(frame);
        if (lines < 0 || lines > frames) throw new IllegalArgumentException("字幕行数超限");
        return lines == 0 ? -1 : frame * lines / frames;
    }
    public float zoom(int frame) {
        float t = (frame % perImage) / (float)(perImage - 1);
        if ((image(frame) & 1) != 0) t = 1 - t;
        return 1f + .12f * t * t * (3 - 2 * t);
    }
}