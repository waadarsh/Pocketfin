package com.fishbowl.app;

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
        File root = folder.newFolder();
        File bin = new File(root, "bin");
        assertTrue(bin.mkdirs());
        File launcher = new File("src/main/programs/libffmpegsh.so");
        Files.copy(launcher.toPath(), new File(bin, "ffmpeg").toPath());
        write(new File(bin, "ffprobe"), "#!/bin/sh\necho " + format + ",24/1\n");
        write(new File(bin, "ffmpeg.bin"), "#!/bin/sh\necho \"$*\" >> \"${0%/*}/calls\"\n"
                + (noOpenCl ? "case \"$*\" in *opencl*) exit 1 ;; esac\n" : ""));
        write(new File(root, "use-video-chip"), "");

        // Android will not run the bundle's own helpers, such as head, from the app's storage
        File broken = new File(root, "broken");
        assertTrue(broken.mkdirs());
        write(new File(broken, "head"), "#!/bin/sh\necho 'head: Permission denied' >&2\nexit 126\n");

        List<String> command = new java.util.ArrayList<>(java.util.Arrays.asList(
                "sh", bin.getPath().replace('\\', '/') + "/ffmpeg", "-i", "in.mkv", "-codec:v:0", "libx264"));
        if (filter != null) command.addAll(java.util.Arrays.asList("-vf", filter));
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
        return calls.get(calls.size() - 1);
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
    public void toneMapsOnTheProcessorWithItsOwnDecoderWhereOpenClFails() throws Exception {
        String last = transcode("hevc", HDR, true);
        assertTrue(last, last.startsWith("-i in.mkv"));
        assertTrue(last, last.contains(HDR));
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

    @Test
    public void decodesOnTheChipWhereItCan() throws Exception {
        for (String format : new String[]{"h264", "hevc", "vp9", "av1"}) {
            String last = transcode(format);
            assertTrue(last, last.contains("-c:v " + format + "_mediacodec -i in.mkv"));
            assertTrue(last, last.contains("h264_mediacodec"));
        }
    }

    @Test
    public void leavesOtherFormatsToTheProcessorToDecode() throws Exception {
        String last = transcode("mpeg2video");
        assertTrue(last, last.startsWith("-i in.mkv"));
        assertTrue(last, last.contains("h264_mediacodec"));
    }
}
