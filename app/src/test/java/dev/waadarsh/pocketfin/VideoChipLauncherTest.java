package dev.waadarsh.pocketfin;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Assume;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;
import java.util.concurrent.TimeUnit;

/** Runs the FFmpeg launcher script with stand-ins for FFmpeg and FFprobe. */
public class VideoChipLauncherTest {

    @Rule
    public TemporaryFolder folder = new TemporaryFolder();

    private static void write(File file, String text) throws IOException {
        Files.write(file.toPath(), text.getBytes(StandardCharsets.UTF_8));
        file.setExecutable(true);
    }

    /** The arguments the real FFmpeg was finally started with, for a source in this format. */
    private String transcode(String format) throws Exception {
        return transcode(format, null, false);
    }

    private String transcode(String format, String filter, boolean noOpenCl) throws Exception {
        return transcode(format, filter, noOpenCl, "libx264");
    }

    private String transcode(String format, String filter, boolean noOpenCl, String encoder,
            String... output) throws Exception {
        File root = folder.newFolder();
        File bin = new File(root, "bin");
        assertTrue(bin.mkdirs());
        File launcher = new File("src/main/programs/libffmpegsh.so");
        Files.copy(launcher.toPath(), new File(bin, "ffmpeg").toPath());
        write(new File(bin, "ffprobe"), "#!/bin/sh\nprintf 'index=0\\ncodec_name=" + format
                + "\\nwidth=3840\\nheight=2160\\nr_frame_rate=24/1\\n'\n");
        write(new File(bin, "ffmpeg.bin"), "#!/bin/sh\necho \"$*\" >> \"${0%/*}/calls\"\n"
                + (noOpenCl ? "case \"$*\" in *opencl*) exit 1 ;; esac\n" : ""));
        write(new File(root, "use-video-chip"), "");

        // Android will not run the bundle's own helpers, such as head, from the app's storage
        File broken = new File(root, "broken");
        assertTrue(broken.mkdirs());
        write(new File(broken, "head"), "#!/bin/sh\necho 'head: Permission denied' >&2\nexit 126\n");

        List<String> command = new java.util.ArrayList<>(java.util.Arrays.asList(
                "sh", bin.getPath().replace('\\', '/') + "/ffmpeg", "-i", "in.mkv", "-codec:v:0", encoder));
        if (filter != null) command.addAll(java.util.Arrays.asList("-vf", filter));
        command.addAll(java.util.Arrays.asList(output));
        command.add("out.ts");
        ProcessBuilder run = new ProcessBuilder(command);
        run.redirectErrorStream(true);
        String path = "PATH";
        for (String name : run.environment().keySet()) {
            if (name.equalsIgnoreCase(path)) path = name;
        }
        run.environment().put(path, broken.getAbsolutePath() + File.pathSeparator + run.environment().get(path));
        Process process;
        try {
            process = run.start();
        } catch (IOException noShell) {
            Assume.assumeNoException(noShell);
            return "";
        }
        assertTrue(process.waitFor(30, TimeUnit.SECONDS));
        assertEquals(0, process.exitValue());
        List<String> calls = Files.readAllLines(new File(bin, "calls").toPath(), StandardCharsets.UTF_8);
        // Every conversion also reports its progress for the Home screen, ahead of everything else
        return calls.get(calls.size() - 1).replaceFirst("^-progress \\S+ ", "");
    }

    private static final String RESIZE =
            "setparams=colorspace=bt709,scale=trunc(iw/4)*2:trunc(ow/a/2)*2,format=yuv420p";

    @Test
    public void resizesOnTheGraphicsChip() throws Exception {
        String last = transcode("hevc", RESIZE, false);
        assertTrue(last, last.startsWith("-init_hw_device opencl=ocl -filter_hw_device ocl -c:v hevc_mediacodec"));
        assertTrue(last, last.contains("setparams=colorspace=bt709,hwupload,"
                + "scale_opencl=w=trunc(iw/4)*2:h=trunc(ow/a/2)*2:format=nv12,hwdownload,format=nv12"));
    }

    @Test
    public void keepsTheProcessorResizeWhereOpenClFails() throws Exception {
        String last = transcode("hevc", RESIZE, true);
        assertTrue(last, last.startsWith("-c:v hevc_mediacodec -i in.mkv"));
        assertTrue(last, last.contains(RESIZE));
    }

    @Test
    public void leavesToneMappingAndBurnedSubtitlesAlone() throws Exception {
        for (String filter : new String[]{"tonemapx=tonemap=bt2390,scale=1280:720,format=yuv420p",
                "[0:2]scale,format=yuv420p[sub];[0:0][sub]overlay"}) {
            assertTrue(!transcode("hevc", filter, false).contains("opencl"));
        }
    }

    private static final String HDR = "setparams=color_trc=smpte2084,"
            + "scale=trunc(iw/4)*2:trunc(ow/a/2)*2,tonemapx=tonemap=bt2390:peak=100:p=bt709:format=yuv420p";

    @Test
    public void toneMapsHdrOnTheGraphicsChip() throws Exception {
        String last = transcode("hevc", HDR, false);
        assertTrue(last, last.startsWith("-init_hw_device opencl=ocl -filter_hw_device ocl -c:v hevc_mediacodec"));
        assertTrue(last, last.contains("setparams=color_trc=smpte2084,format=p010,hwupload,"
                + "scale_opencl=w=trunc(iw/4)*2:h=trunc(ow/a/2)*2:format=p010,"
                + "tonemap_opencl=tonemap=bt2390:peak=100:p=bt709:format=nv12,hwdownload,format=nv12"));
    }

    @Test
    public void toneMapsHlgOnTheGraphicsChipToo() throws Exception {
        String last = transcode("hevc", HDR.replace("smpte2084", "arib-std-b67"), false);
        assertTrue(last, last.contains("setparams=color_trc=arib-std-b67,format=p010,hwupload,"));
        assertTrue(last, last.contains("tonemap_opencl="));
    }

    @Test
    public void toneMapsOnTheProcessorWithItsOwnDecoderWhereOpenClFails() throws Exception {
        String last = transcode("hevc", HDR, true);
        assertTrue(last, last.startsWith("-i in.mkv"));
        assertTrue(last, last.contains(HDR));
    }

    /** The final FFmpeg arguments for a Jellyfin HLS command, with a stand-in for app_process. */
    private String piped(int trialExit) throws Exception {
        File root = folder.newFolder();
        File bin = new File(root, "bin");
        assertTrue(bin.mkdirs());
        Files.copy(new File("src/main/programs/libffmpegsh.so").toPath(), new File(bin, "ffmpeg").toPath());
        write(new File(bin, "ffprobe"), "#!/bin/sh\nprintf 'index=0\\ncodec_name=hevc\\nwidth=3840\\nheight=2160\\nr_frame_rate=30/1\\n'\n");
        write(new File(bin, "ffmpeg.bin"), "#!/bin/sh\necho \"$*\" >> \"${0%/*}/calls\"\n");
        write(new File(root, "use-video-chip"), "");
        write(new File(root, "video-pipe"), "base.apk\n");
        File fake = new File(root, "app_process");
        write(fake, trialExit == 0 ? "#!/bin/sh\necho ok > \"${10}\"\n" : "#!/bin/sh\nexit " + trialExit + "\n");
        ProcessBuilder run = new ProcessBuilder("sh", bin.getPath().replace('\\', '/') + "/ffmpeg",
                "-ss", "00:00:06.000", "-i", "in.mkv", "-map", "0:0", "-map", "0:1", "-codec:v:0", "libx264",
                "-b:v", "2000000", "-maxrate", "2000000", "-bufsize", "4000000", "-force_key_frames:0",
                "expr:gte(t,n_forced*3)", "-vf", HDR, "-codec:a:0", "copy", "-copyts", "-f", "hls", "-hls_time", "3", "out.m3u8");
        run.environment().put("APP_PROCESS", fake.getAbsolutePath().replace('\\', '/'));
        run.redirectErrorStream(true);
        Process process;
        try {
            process = run.start();
        } catch (IOException noShell) {
            Assume.assumeNoException(noShell);
            return "";
        }
        assertTrue(process.waitFor(30, TimeUnit.SECONDS));
        assertEquals(0, process.exitValue());
        List<String> calls = Files.readAllLines(new File(bin, "calls").toPath(), StandardCharsets.UTF_8);
        return calls.get(calls.size() - 1);
    }

    @Test
    public void takesHdrVideoFromThePipeAndLeavesTheRestToFfmpeg() throws Exception {
        String last = piped(0);
        assertTrue(last, last.contains("-ss 00:00:06.000 -i in.mkv -probesize 32768 -analyzeduration 0 "
                + "-thread_queue_size 512 -f flv -i "));
        assertTrue(last, last.contains("-map 1:0 -map 0:1 -codec:v:0 copy -codec:a:0 copy -copyts -f hls -hls_time 2 out.m3u8"));
        assertTrue(last, !last.contains("tonemap") && !last.contains("2000000") && !last.contains("n_forced"));
    }

    @Test
    public void keepsTheOldWayWhereThePipeCannotTakeTheFile() throws Exception {
        String last = piped(3);
        assertTrue(last, !last.contains("-f flv"));
        assertTrue(last, last.contains("scale_opencl") && last.contains("h264_mediacodec"));
    }

    @Test
    public void refusesNewVideoConversionsWhileTooHot() throws Exception {
        assertEquals(1, run("-i", "in.mkv", "-codec:v:0", "libx264", "out.ts"));
        assertEquals(0, run("-i", "in.mkv", "-codec:v:0", "copy", "-codec:a:0", "aac", "out.ts"));
    }

    /** The launcher's exit code with the too-hot flag set. */
    private int run(String... arguments) throws Exception {
        File root = folder.newFolder();
        File bin = new File(root, "bin");
        assertTrue(bin.mkdirs());
        Files.copy(new File("src/main/programs/libffmpegsh.so").toPath(), new File(bin, "ffmpeg").toPath());
        write(new File(bin, "ffmpeg.bin"), "#!/bin/sh\nexit 0\n");
        write(new File(root, "too-hot"), "");
        java.util.List<String> command = new java.util.ArrayList<>();
        command.add("sh");
        command.add(bin.getPath().replace('\\', '/') + "/ffmpeg");
        command.addAll(java.util.Arrays.asList(arguments));
        Process process;
        try {
            process = new ProcessBuilder(command).redirectErrorStream(true).start();
        } catch (IOException noShell) {
            Assume.assumeNoException(noShell);
            return -1;
        }
        assertTrue(process.waitFor(30, TimeUnit.SECONDS));
        return process.exitValue();
    }

    /** A launcher on a phone with little memory; FFmpeg waits while the "hold" file is there. */
    private File lowMemoryRoot(boolean chip, boolean noOpenCl) throws IOException {
        File root = folder.newFolder();
        File bin = new File(root, "bin");
        assertTrue(bin.mkdirs());
        Files.copy(new File("src/main/programs/libffmpegsh.so").toPath(), new File(bin, "ffmpeg").toPath());
        write(new File(bin, "ffprobe"), "#!/bin/sh\nprintf 'index=0\\ncodec_name=hevc\\nwidth=3840\\nheight=2160\\nr_frame_rate=24/1\\n'\n");
        write(new File(bin, "ffmpeg.bin"), "#!/bin/sh\ni=0\nwhile [ -e \"${0%/*}/hold\" ] && [ $i -lt 300 ]; do sleep 0.1; i=$((i+1)); done\n"
                + (noOpenCl ? "case \"$*\" in *opencl*) exit 1 ;; esac\n" : "") + "exit 0\n");
        write(new File(root, "low-memory"), "");
        if (chip) write(new File(root, "use-video-chip"), "");
        return root;
    }

    private Process launch(File root, String... arguments) throws IOException {
        List<String> command = new java.util.ArrayList<>();
        command.add("sh");
        command.add(new File(root, "bin").getPath().replace('\\', '/') + "/ffmpeg");
        command.addAll(java.util.Arrays.asList(arguments));
        try {
            return new ProcessBuilder(command).redirectErrorStream(true)
                    .redirectOutput(new File(root, "log")).start();
        } catch (IOException noShell) {
            Assume.assumeNoException(noShell);
            throw noShell;
        }
    }

    private int exit(File root, String... arguments) throws Exception {
        Process process = launch(root, arguments);
        assertTrue(process.waitFor(30, TimeUnit.SECONDS));
        return process.exitValue();
    }

    private static String refusal(File root) {
        String reason = ConversionRefusals.take(new File(root, "refused"));
        return reason == null ? "" : reason;
    }

    private static final String[] CONVERT = {"-i", "in.mkv", "-codec:v:0", "libx264", "out.ts"};

    @Test
    public void convertsOneVideoAtATimeOnLittleMemory() throws Exception {
        File root = lowMemoryRoot(false, false);
        File hold = new File(root, "bin/hold");
        write(hold, "");
        Process first = launch(root, CONVERT);
        File lock = new File(root, "converting");
        for (int i = 0; i < 200 && lock.length() == 0; i++) Thread.sleep(50);

        assertEquals(1, exit(root, CONVERT));
        assertEquals("busy", refusal(root));

        Files.delete(hold.toPath());
        assertTrue(first.waitFor(30, TimeUnit.SECONDS));
        // The first has gone, so its note no longer counts
        assertEquals(0, exit(root, CONVERT));
        assertEquals("", refusal(root));
    }

    @Test
    public void leavesOutToneMappingWhenSwitchedOff() throws Exception {
        File root = lowMemoryRoot(false, false);
        write(new File(root, "no-tonemap"), "");
        write(new File(root, "bin/ffmpeg.bin"), "#!/bin/sh\necho \"$*\" >> \"${0%/*}/calls\"\n");
        String[] hdr = {"-i", "in.mkv", "-codec:v:0", "libx264", "-vf",
                "scale=1280:720,tonemapx=tonemap=bt2390:format=yuv420p", "out.ts"};

        // With little memory this would be refused if the tone mapping were still there
        assertEquals(0, exit(root, hdr));
        assertEquals("", refusal(root));
        String calls = new String(Files.readAllBytes(new File(root, "bin/calls").toPath()), StandardCharsets.UTF_8);
        assertTrue(calls, calls.contains("scale=1280:720,format=yuv420p out.ts"));
    }

    @Test
    public void convertsTwoVideosAtATimeOtherwise() throws Exception {
        File root = lowMemoryRoot(false, false);
        Files.delete(new File(root, "low-memory").toPath());
        File hold = new File(root, "bin/hold");
        write(hold, "");
        Process first = launch(root, CONVERT);
        File lock = new File(root, "converting");
        for (int i = 0; i < 200 && lock.length() == 0; i++) Thread.sleep(50);
        Process second = launch(root, CONVERT);
        File other = new File(root, "converting2");
        for (int i = 0; i < 200 && other.length() == 0; i++) Thread.sleep(50);

        assertEquals(1, exit(root, CONVERT));
        assertEquals("full", refusal(root));

        Files.delete(hold.toPath());
        assertTrue(first.waitFor(30, TimeUnit.SECONDS));
        assertTrue(second.waitFor(30, TimeUnit.SECONDS));
        assertEquals(0, exit(root, CONVERT));
        assertEquals("", refusal(root));
    }

    @Test
    public void copyingTheVideoIsNotAConversion() throws Exception {
        File root = lowMemoryRoot(false, false);
        write(new File(root, "converting"), "1\n");
        assertEquals(0, exit(root, "-i", "in.mkv", "-codec:v:0", "copy", "-vf", HDR, "out.ts"));
        assertEquals("", refusal(root));
    }

    @Test
    public void refusesToneMappingOnTheProcessorOnLittleMemory() throws Exception {
        String[] hdr = {"-i", "in.mkv", "-codec:v:0", "libx264", "-vf", HDR, "out.ts"};
        File chipOff = lowMemoryRoot(false, false);
        assertEquals(1, exit(chipOff, hdr));
        assertEquals("tonemap", refusal(chipOff));

        File noOpenCl = lowMemoryRoot(true, true);
        assertEquals(1, exit(noOpenCl, hdr));
        assertEquals("tonemap", refusal(noOpenCl));

        File graphicsChip = lowMemoryRoot(true, false);
        assertEquals(0, exit(graphicsChip, hdr));
        assertEquals("", refusal(graphicsChip));
    }

    @Test
    public void decodesOnTheChipWhereItCan() throws Exception {
        for (String format : new String[]{"h264", "hevc", "vp9", "av1"}) {
            String last = transcode(format);
            assertTrue(last, last.contains("-c:v " + format + "_mediacodec -i in.mkv"));
            assertTrue(last, last.contains("h264_mediacodec"));
        }
    }

    @Test
    public void repeatsTheH264HeadersInMpegTsSegments() throws Exception {
        String repeat = " -flags:v +global_header -bsf:v dump_extra=freq=keyframe out.ts";
        String last = transcode("h264", null, false, "libx264", "-hls_segment_type", "mpegts");
        assertTrue(last, last.endsWith(repeat));
        // Fragmented MP4 keeps them in its first part, and the chip's HEVC cannot be mended this way
        assertTrue(!transcode("h264", null, false, "libx264", "-hls_segment_type", "fmp4").contains("dump_extra"));
        assertTrue(!transcode("h264", null, false, "libx265", "-hls_segment_type", "mpegts").contains("dump_extra"));
    }

    @Test
    public void asksTheChipForHevcThroughItsNativeInterface() throws Exception {
        String last = transcode("h264", null, false, "libx265");
        assertTrue(last, last.contains("hevc_mediacodec -ndk_codec 1 -ndk_async 1"));
        assertTrue(!transcode("h264").contains("-ndk_codec"));
    }

    @Test
    public void leavesOtherFormatsToTheProcessorToDecode() throws Exception {
        String last = transcode("mpeg2video");
        assertTrue(last, last.startsWith("-i in.mkv"));
        assertTrue(last, last.contains("h264_mediacodec"));
    }
}
