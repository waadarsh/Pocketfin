package dev.waadarsh.pocketfin;

import android.graphics.SurfaceTexture;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.opengl.EGL14;
import android.opengl.EGLConfig;
import android.opengl.EGLContext;
import android.opengl.EGLDisplay;
import android.opengl.EGLExt;
import android.opengl.EGLSurface;
import android.opengl.GLES20;
import android.os.Bundle;
import android.os.Handler;
import android.os.HandlerThread;
import android.system.Os;
import android.view.Surface;

import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * HDR to SDR without the frames ever leaving the chips: the video chip decodes and tone maps, the
 * graphics chip resizes, the video chip encodes. FFmpeg does everything else and reads the result
 * from a named pipe as FLV, which carries the timestamps.
 *
 * <p>Run by the FFmpeg launcher with app_process, outside the app's own process, so it may only use
 * the platform. Arguments: input, start time, scale filter, bit rate, segment seconds, output pipe,
 * info file, ready file. The ready file gets "ok" once a first frame is made, else "no".
 */
public final class VideoPipe {
    /** The decoder's own tone mapping is darker than FFmpeg's; this lifts the mid tones to match. */
    private static final float LIFT = 1.8f;
    /**
     * Frames the encoder may hold at once. Drawing into a full encoder blocks, and it only empties
     * when this same thread collects its output, so drawing without a limit can stop for good.
     */
    private static final int MAX_IN_ENCODER = 6;

    private VideoPipe() {}

    public static void main(String[] args) {
        int code;
        try {
            code = run(args);
        } catch (Throwable e) {
            System.err.println("Pocketfin video pipe: " + e);
            e.printStackTrace();
            code = 1;
        }
        if (code != 0 && args.length > 7 && !pipeOpened) report(args[7], "no");
        System.exit(code);
    }

    private static boolean pipeOpened;

    /** Tells the launch script whether to go on; renamed into place so it is never read half made. */
    private static void report(String path, String state) {
        File part = new File(path + ".part");
        try (OutputStream out = new FileOutputStream(part)) {
            out.write((state + "\n").getBytes("UTF-8"));
        } catch (IOException e) {
            System.err.println("Pocketfin video pipe: " + e);
        }
        if (!part.renameTo(new File(path))) System.err.println("Pocketfin video pipe: could not report");
    }
    private static volatile long lastProgress;
    /** True while writing to the pipe, which blocks for as long as FFmpeg is paused. */
    private static volatile boolean writing;
    private static final long STUCK_NS = 15_000_000_000L;

    /**
     * A call into the chip or the graphics driver that never returns cannot be noticed by the loop
     * that made it. This ends the program then, so FFmpeg finishes and Jellyfin can start again
     * instead of the player waiting for ever.
     */
    private static void watchStall() {
        Thread watch = new Thread(() -> {
            while (writing || System.nanoTime() - lastProgress < STUCK_NS) {
                try {
                    Thread.sleep(1000);
                } catch (InterruptedException e) {
                    return;
                }
            }
            System.err.println("Pocketfin video pipe: stopped answering");
            Runtime.getRuntime().halt(1);
        });
        watch.setDaemon(true);
        watch.start();
    }

    /**
     * The chip decoder, asked to run as fast as it can. It can turn that down, for instance while
     * it is still letting go of the trial run's codecs, so it is asked again, at last without it.
     */
    private static MediaCodec startDecoder(MediaFormat in, Surface surface) throws IOException, InterruptedException {
        for (int attempt = 1; ; attempt++) {
            MediaCodec decoder = MediaCodec.createDecoderByType(in.getString(MediaFormat.KEY_MIME));
            try {
                decoder.configure(in, surface, null, 0);
                return decoder;
            } catch (MediaCodec.CodecException e) {
                decoder.release();
                System.err.println("Pocketfin video pipe: decoder attempt " + attempt + ": " + e.getDiagnosticInfo());
                if (attempt == 4) throw e;
                if (attempt == 2) in.removeKey(MediaFormat.KEY_OPERATING_RATE);
                Thread.sleep(300L * attempt);
            }
        }
    }

    /** The output size Jellyfin's scale filter asks for, or null for a form this class does not know. */
    static int[] outputSize(String filter, int width, int height) {
        if (filter == null || width <= 0 || height <= 0) return null;
        String f = filter.replace("\\", "");
        int maxWidth;
        int maxHeight = 0;
        Matcher both = Pattern.compile("scale=trunc\\(min\\(max\\(iw,ih\\*a\\),min\\((\\d+),(\\d+)\\*a\\)\\)/2\\)\\*2:").matcher(f);
        Matcher one = Pattern.compile("scale=trunc\\(min\\(max\\(iw,ih\\*a\\),(\\d+)\\)/2\\)\\*2:trunc\\(ow/a/2\\)\\*2").matcher(f);
        Matcher fixed = Pattern.compile("scale=(\\d+):(\\d+)(,|$)").matcher(f);
        if (both.find()) {
            maxWidth = Integer.parseInt(both.group(1));
            maxHeight = Integer.parseInt(both.group(2));
        } else if (one.find()) {
            maxWidth = Integer.parseInt(one.group(1));
        } else if (fixed.find()) {
            return new int[]{Integer.parseInt(fixed.group(1)), Integer.parseInt(fixed.group(2))};
        } else {
            return null;
        }
        double aspect = (double) width / height;
        double wanted = Math.min(width, maxWidth);
        if (maxHeight > 0) wanted = Math.min(wanted, maxHeight * aspect);
        int w = (int) (wanted / 2) * 2;
        // The two-limit form works the height out on its own, not from the rounded width
        double tall = maxHeight > 0 ? Math.min(height, Math.min(maxWidth / aspect, maxHeight)) : w / aspect;
        int h = (int) (tall / 2) * 2;
        return w > 0 && h > 0 ? new int[]{w, h} : null;
    }

    /** FFmpeg's -ss value, seconds or h:m:s, in microseconds. */
    static long startUs(String time) {
        if (time == null || time.isEmpty()) return 0;
        String t = time.endsWith("s") ? time.substring(0, time.length() - 1) : time;
        double seconds = 0;
        for (String part : t.split(":")) seconds = seconds * 60 + Double.parseDouble(part);
        return Math.max(0, Math.round(seconds * 1_000_000));
    }

    private static int run(String[] args) throws Exception {
        // Jellyfin writes local paths the way FFmpeg reads them, file:/...
        String input = args[0].startsWith("file:") ? args[0].substring(5) : args[0];
        long startUs = startUs(args[1]);
        String filter = args[2];
        int bitRate = Integer.parseInt(args[3]);
        long segmentUs = Integer.parseInt(args[4]) * 1_000_000L;
        String output = args[5];
        String infoFile = args[6];
        String ready = args[7];
        watchParent();
        lastProgress = System.nanoTime();
        watchStall();

        MediaExtractor extractor = new MediaExtractor();
        extractor.setDataSource(input);
        MediaFormat in = null;
        for (int i = 0; i < extractor.getTrackCount() && in == null; i++) {
            MediaFormat format = extractor.getTrackFormat(i);
            if (format.getString(MediaFormat.KEY_MIME).startsWith("video/")) {
                extractor.selectTrack(i);
                in = format;
            }
        }
        if (in == null) return 2;
        int rotation = in.containsKey(MediaFormat.KEY_ROTATION) ? in.getInteger(MediaFormat.KEY_ROTATION) : 0;
        boolean sideways = rotation == 90 || rotation == 270;
        int width = in.getInteger(sideways ? MediaFormat.KEY_HEIGHT : MediaFormat.KEY_WIDTH);
        int height = in.getInteger(sideways ? MediaFormat.KEY_WIDTH : MediaFormat.KEY_HEIGHT);
        int[] size = outputSize(filter, width, height);
        if (size == null) return 2;
        int frameRate = in.containsKey(MediaFormat.KEY_FRAME_RATE) ? in.getInteger(MediaFormat.KEY_FRAME_RATE) : 30;
        if (startUs > 0) extractor.seekTo(startUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC);

        MediaFormat out = MediaFormat.createVideoFormat("video/avc", size[0], size[1]);
        out.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface);
        out.setInteger(MediaFormat.KEY_BIT_RATE, bitRate);
        out.setInteger(MediaFormat.KEY_FRAME_RATE, frameRate);
        // Keyframes are asked for at the segment boundaries, not on the encoder's own clock
        out.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 3600);
        out.setInteger(MediaFormat.KEY_COLOR_STANDARD, MediaFormat.COLOR_STANDARD_BT709);
        out.setInteger(MediaFormat.KEY_COLOR_TRANSFER, MediaFormat.COLOR_TRANSFER_SDR_VIDEO);
        out.setInteger(MediaFormat.KEY_COLOR_RANGE, MediaFormat.COLOR_RANGE_LIMITED);
        MediaCodec encoder = MediaCodec.createEncoderByType("video/avc");
        encoder.configure(out, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
        Surface surface = encoder.createInputSurface();
        encoder.start();
        Gl gl = new Gl(surface, size[0], size[1]);

        in.setInteger(MediaFormat.KEY_COLOR_TRANSFER_REQUEST, MediaFormat.COLOR_TRANSFER_SDR_VIDEO);
        in.setInteger(MediaFormat.KEY_ALLOW_FRAME_DROP, 0);
        in.setInteger(MediaFormat.KEY_OPERATING_RATE, 480);
        MediaCodec decoder = startDecoder(in, gl.input);
        if (decoder.getInputFormat().getInteger(MediaFormat.KEY_COLOR_TRANSFER_REQUEST, 0)
                != MediaFormat.COLOR_TRANSFER_SDR_VIDEO) {
            return 3; // this phone's decoder cannot tone map
        }
        decoder.start();
        try (OutputStream info = new FileOutputStream(infoFile, true)) {
            info.write(("out=" + size[0] + "x" + size[1] + "\n").getBytes("UTF-8"));
        }

        Flv flv = null;
        byte[] header = null;
        MediaCodec.BufferInfo buffer = new MediaCodec.BufferInfo();
        boolean fed = false;
        boolean decoded = false;
        boolean done = false;
        int encoded = 0;
        int drawn = 0;
        long nextKeyUs = startUs + segmentUs;
        long halfFrameUs = 500_000L / Math.max(1, frameRate);
        lastProgress = System.nanoTime();
        while (!done) {
            if (!fed) {
                int i = decoder.dequeueInputBuffer(0);
                if (i >= 0) {
                    int n = extractor.readSampleData(decoder.getInputBuffer(i), 0);
                    if (n < 0) {
                        decoder.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                        fed = true;
                    } else {
                        decoder.queueInputBuffer(i, 0, n, extractor.getSampleTime(), 0);
                        extractor.advance();
                    }
                }
            }
            // An encoder that skipped a frame must not hold the decoder back for ever
            boolean room = drawn - encoded < MAX_IN_ENCODER || System.nanoTime() - lastProgress > 200_000_000L;
            if (!decoded && room) {
                int i = decoder.dequeueOutputBuffer(buffer, 0);
                if (i >= 0) {
                    boolean end = (buffer.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0;
                    long pts = buffer.presentationTimeUs;
                    // Frames between the keyframe we had to start at and the wanted time are not shown
                    boolean show = buffer.size > 0 && pts >= startUs - halfFrameUs;
                    decoder.releaseOutputBuffer(i, show);
                    if (show) {
                        if (pts >= nextKeyUs - halfFrameUs) {
                            Bundle key = new Bundle();
                            key.putInt(MediaCodec.PARAMETER_KEY_REQUEST_SYNC_FRAME, 0);
                            encoder.setParameters(key);
                            nextKeyUs += segmentUs;
                        }
                        gl.draw(pts * 1000);
                        drawn++;
                    }
                    if (end) {
                        decoded = true;
                        encoder.signalEndOfInputStream();
                    }
                    lastProgress = System.nanoTime();
                }
            }
            int i = encoder.dequeueOutputBuffer(buffer, decoded || !room ? 2000 : 0);
            if (i >= 0) {
                if (buffer.size > 0) {
                    ByteBuffer data = encoder.getOutputBuffer(i);
                    byte[] bytes = new byte[buffer.size];
                    data.position(buffer.offset);
                    data.get(bytes);
                    boolean config = (buffer.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0;
                    boolean key = (buffer.flags & MediaCodec.BUFFER_FLAG_KEY_FRAME) != 0;
                    if (flv == null && config) {
                        header = bytes;
                    } else {
                        // Opening the pipe and writing to it both wait for FFmpeg, however long it takes
                        writing = true;
                        if (flv == null) {
                            // The first frame proves the whole chain works
                            report(ready, "ok");
                            pipeOpened = true;
                            flv = new Flv(new BufferedOutputStream(new FileOutputStream(output), 1 << 16));
                            if (header != null) flv.write(header, true, false, 0);
                        }
                        flv.write(bytes, config, key, buffer.presentationTimeUs / 1000);
                        lastProgress = System.nanoTime();
                        writing = false;
                    }
                    if (!config) encoded++;
                }
                if ((buffer.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) done = true;
                encoder.releaseOutputBuffer(i, false);
                lastProgress = System.nanoTime();
            }
        }
        if (flv != null) flv.close();
        return encoded > 0 ? 0 : 1;
    }

    /** FFmpeg is this program's parent; when it goes, so does this. */
    private static void watchParent() {
        Thread watch = new Thread(() -> {
            while (Os.getppid() != 1) {
                try {
                    Thread.sleep(1000);
                } catch (InterruptedException e) {
                    return;
                }
            }
            System.exit(0);
        });
        watch.setDaemon(true);
        watch.start();
    }

    /** Just enough of FLV to carry H.264 and its timestamps to FFmpeg. */
    static final class Flv {
        private final OutputStream out;
        private boolean configured;

        Flv(OutputStream out) throws IOException {
            this.out = out;
            out.write(new byte[]{'F', 'L', 'V', 1, 1, 0, 0, 0, 9, 0, 0, 0, 0});
        }

        /** @param annexB NAL units with start codes, as Android's encoders give them */
        void write(byte[] annexB, boolean config, boolean key, long millis) throws IOException {
            List<byte[]> units = units(annexB);
            ByteArrayOutputStream body = new ByteArrayOutputStream(annexB.length + 16);
            if (config) {
                byte[] sps = null;
                byte[] pps = null;
                for (byte[] u : units) {
                    if ((u[0] & 0x1f) == 7) sps = u;
                    if ((u[0] & 0x1f) == 8) pps = u;
                }
                if (sps == null || pps == null || configured) return;
                configured = true;
                body.write(new byte[]{0x17, 0, 0, 0, 0, 1, sps[1], sps[2], sps[3], (byte) 0xff, (byte) 0xe1});
                body.write(sps.length >> 8);
                body.write(sps.length);
                body.write(sps);
                body.write(1);
                body.write(pps.length >> 8);
                body.write(pps.length);
                body.write(pps);
                tag(body.toByteArray(), 0);
                return;
            }
            body.write(new byte[]{(byte) (key ? 0x17 : 0x27), 1, 0, 0, 0});
            for (byte[] u : units) {
                body.write(u.length >>> 24);
                body.write(u.length >>> 16);
                body.write(u.length >>> 8);
                body.write(u.length);
                body.write(u);
            }
            tag(body.toByteArray(), millis);
        }

        private void tag(byte[] body, long millis) throws IOException {
            int n = body.length;
            out.write(new byte[]{9, (byte) (n >> 16), (byte) (n >> 8), (byte) n,
                    (byte) (millis >> 16), (byte) (millis >> 8), (byte) millis, (byte) (millis >> 24), 0, 0, 0});
            out.write(body);
            int total = n + 11;
            out.write(new byte[]{(byte) (total >>> 24), (byte) (total >>> 16), (byte) (total >>> 8), (byte) total});
            out.flush();
        }

        static List<byte[]> units(byte[] b) {
            List<byte[]> units = new ArrayList<>();
            int start = -1;
            for (int i = 0; i + 2 < b.length; i++) {
                if (b[i] != 0 || b[i + 1] != 0 || b[i + 2] != 1) continue;
                if (start >= 0) add(units, b, start, i > 0 && b[i - 1] == 0 ? i - 1 : i);
                start = i + 3;
                i += 2;
            }
            if (start >= 0) add(units, b, start, b.length);
            return units;
        }

        private static void add(List<byte[]> units, byte[] b, int from, int to) {
            if (to <= from) return;
            byte[] u = new byte[to - from];
            System.arraycopy(b, from, u, 0, u.length);
            units.add(u);
        }

        void close() throws IOException {
            out.close();
        }
    }

    /** Decoder frames arrive as a texture; they are drawn, smaller, into the encoder's surface. */
    private static final class Gl {
        final Surface input;
        private final SurfaceTexture texture;
        private final Semaphore arrived = new Semaphore(0);
        private final EGLDisplay display;
        private final EGLSurface target;
        private final int program;
        private final float[] matrix = new float[16];
        private final FloatBuffer quad;
        private final int width;
        private final int height;

        Gl(Surface out, int width, int height) {
            this.width = width;
            this.height = height;
            display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY);
            int[] version = new int[2];
            EGL14.eglInitialize(display, version, 0, version, 1);
            EGLConfig[] configs = new EGLConfig[1];
            int[] count = new int[1];
            // 0x3142 is EGL_RECORDABLE_ANDROID
            EGL14.eglChooseConfig(display, new int[]{EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8,
                    EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT, 0x3142, 1,
                    EGL14.EGL_NONE}, 0, configs, 0, 1, count, 0);
            EGLContext context = EGL14.eglCreateContext(display, configs[0], EGL14.EGL_NO_CONTEXT,
                    new int[]{EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE}, 0);
            target = EGL14.eglCreateWindowSurface(display, configs[0], out, new int[]{EGL14.EGL_NONE}, 0);
            if (!EGL14.eglMakeCurrent(display, target, target, context)) {
                throw new IllegalStateException("no graphics context");
            }
            program = GLES20.glCreateProgram();
            GLES20.glAttachShader(program, shader(GLES20.GL_VERTEX_SHADER,
                    "attribute vec2 p; uniform mat4 m; varying vec2 t;"
                            + "void main() { gl_Position = vec4(p, 0., 1.); t = (m * vec4(p * .5 + .5, 0., 1.)).xy; }"));
            GLES20.glAttachShader(program, shader(GLES20.GL_FRAGMENT_SHADER,
                    "#extension GL_OES_EGL_image_external : require\n"
                            + "precision mediump float; uniform samplerExternalOES s; uniform vec2 d; uniform float g;"
                            + "varying highp vec2 t;"
                            + "void main() {"
                            + " vec3 c = .25 * (texture2D(s, t + d).rgb + texture2D(s, t - d).rgb"
                            + "  + texture2D(s, t + vec2(d.x, -d.y)).rgb + texture2D(s, t + vec2(-d.x, d.y)).rgb);"
                            + " float y = dot(c, vec3(.2126, .7152, .0722));"
                            + " gl_FragColor = vec4(c * (g / (1. + (g - 1.) * y)), 1.); }"));
            GLES20.glLinkProgram(program);
            int[] linked = new int[1];
            GLES20.glGetProgramiv(program, GLES20.GL_LINK_STATUS, linked, 0);
            if (linked[0] == 0) throw new IllegalStateException(GLES20.glGetProgramInfoLog(program));
            int[] id = new int[1];
            GLES20.glGenTextures(1, id, 0);
            // 0x8D65 is GL_TEXTURE_EXTERNAL_OES
            GLES20.glBindTexture(0x8D65, id[0]);
            GLES20.glTexParameteri(0x8D65, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR);
            GLES20.glTexParameteri(0x8D65, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR);
            HandlerThread thread = new HandlerThread("frames");
            thread.start();
            texture = new SurfaceTexture(id[0]);
            texture.setOnFrameAvailableListener(t -> arrived.release(), new Handler(thread.getLooper()));
            input = new Surface(texture);
            quad = ByteBuffer.allocateDirect(32).order(ByteOrder.nativeOrder()).asFloatBuffer();
            quad.put(new float[]{-1, -1, 1, -1, -1, 1, 1, 1}).position(0);
        }

        private static int shader(int type, String code) {
            int shader = GLES20.glCreateShader(type);
            GLES20.glShaderSource(shader, code);
            GLES20.glCompileShader(shader);
            return shader;
        }

        void draw(long nanos) throws InterruptedException {
            if (!arrived.tryAcquire(5, TimeUnit.SECONDS)) throw new IllegalStateException("no frame from the decoder");
            texture.updateTexImage();
            texture.getTransformMatrix(matrix);
            GLES20.glViewport(0, 0, width, height);
            GLES20.glUseProgram(program);
            int p = GLES20.glGetAttribLocation(program, "p");
            GLES20.glEnableVertexAttribArray(p);
            GLES20.glVertexAttribPointer(p, 2, GLES20.GL_FLOAT, false, 0, quad);
            GLES20.glUniformMatrix4fv(GLES20.glGetUniformLocation(program, "m"), 1, false, matrix, 0);
            GLES20.glUniform2f(GLES20.glGetUniformLocation(program, "d"), .25f / width, .25f / height);
            GLES20.glUniform1f(GLES20.glGetUniformLocation(program, "g"), LIFT);
            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4);
            EGLExt.eglPresentationTimeANDROID(display, target, nanos);
            EGL14.eglSwapBuffers(display, target);
        }
    }
}
