package com.bbsvfx.client.render;

import com.bbsvfx.BBSVfxAddon;
import com.google.gson.Gson;
import net.fabricmc.loader.api.FabricLoader;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/** Local request/response transport to a Unity Windows Player. */
final class UnityPlayerConnection
{
    private static final Gson JSON = new Gson();
    private static final int PROTOCOL = 0x42425331;
    private static final int START_TIMEOUT_MS = 30000;
    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor(task ->
    {
        Thread thread = new Thread(task, "BBS VFX Unity Player");
        thread.setDaemon(true);
        return thread;
    });

    record ClipSample(int id, float[] root, String bundle, String asset, float seconds, int seed, float intensity, float[] tint) {}
    record Request(int width, int height, float[] view, float[] projection, int scene,
                   double[] cameraOrigin, ClipSample[] clips, boolean depth) {}

    record Reply(Request source, byte[] pixels) {}

    private static volatile Session session;
    private static volatile Process player;
    private static volatile ServerSocket accepting;
    private static volatile boolean stopping;
    private static long retryAfter;
    private static long nextRequestNs;
    private static CompletableFuture<Void> opening;
    private static CompletableFuture<byte[]> pending;
    private static String pendingJson;
    private static Request pendingRequest;
    private static String cachedJson;
    private static Reply latest;
    private static Request failedBatch;

    private UnityPlayerConnection()
    {}

    static Reply render(Request request)
    {
        if (stopping || !System.getProperty("os.name").toLowerCase(Locale.ROOT).startsWith("windows"))
        {
            return null;
        }
        if (session == null)
        {
            openAsync();
            return null;
        }

        String json = JSON.toJson(request);
        if (pending != null && pending.isDone())
        {
            byte[] pixels = pending.isCompletedExceptionally() ? null : pending.getNow(null);
            if (pixels != null)
            {
                latest = new Reply(pendingRequest, pixels);
                cachedJson = pendingJson;
                failedBatch = null;
            }
            else
            {
                failedBatch = pendingRequest;
            }
            pending = null;
        }
        if (json.equals(cachedJson))
        {
            return latest;
        }
        Session current = session;
        long now = System.nanoTime();
        if (current != null && pending == null && now >= nextRequestNs)
        {
            nextRequestNs = now + 33_000_000L;
            pendingRequest = request;
            pendingJson = json;
            int colorLength = request.width * request.height * 4;
            pending = CompletableFuture.supplyAsync(() -> exchange(current, json, colorLength), WORKER);
        }
        return latest != null && canDisplay(latest.source, request) ? latest : null;
    }

    static boolean canDisplay(Request from, Request to)
    {
        if (!sameCast(from, to) || from.width != to.width || from.height != to.height
            || !matricesClose(from.projection, to.projection, 0.003F)
            || !matricesClose(from.view, to.view, 0.15F))
        {
            return false;
        }
        for (int i = 0; i < 3; i++)
        {
            if (Math.abs(from.cameraOrigin[i] - to.cameraOrigin[i]) > 1.5) return false;
        }
        for (int i = 0; i < from.clips.length; i++)
        {
            float delay = to.clips[i].seconds - from.clips[i].seconds;
            if (delay < -0.0001F || delay > 0.27F) return false;
        }
        return true;
    }

    static boolean owns(Request request)
    {
        if (failedBatch != null && sameCast(failedBatch, request)) return false;
        return session != null || opening != null && !opening.isDone();
    }

    private static boolean sameCast(Request a, Request b)
    {
        if (a.scene != b.scene || a.clips.length != b.clips.length) return false;
        for (int i = 0; i < a.clips.length; i++)
        {
            ClipSample x = a.clips[i];
            ClipSample y = b.clips[i];
            if (x.id != y.id || !x.bundle.equals(y.bundle) || !x.asset.equals(y.asset)) return false;
        }
        return true;
    }

    private static boolean matricesClose(float[] a, float[] b, float tolerance)
    {
        for (int i = 0; i < a.length; i++)
        {
            if (Math.abs(a[i] - b[i]) > tolerance) return false;
        }
        return true;
    }

    private static void openAsync()
    {
        long now = System.nanoTime();
        if (now < retryAfter || opening != null && !opening.isDone())
        {
            return;
        }
        retryAfter = now + TimeUnit.SECONDS.toNanos(15);
        Path exe = FabricLoader.getInstance().getConfigDir().resolve("bbs/vfx-runtime/BbsVfxPlayer.exe").toAbsolutePath();
        if (Files.isRegularFile(exe))
        {
            opening = CompletableFuture.runAsync(() -> open(exe), WORKER);
        }
    }

    private static void open(Path executable)
    {
        closeTransport();
        String token = UUID.randomUUID().toString();
        try (ServerSocket server = new ServerSocket())
        {
            accepting = server;
            server.bind(new InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), 1);
            server.setSoTimeout(START_TIMEOUT_MS);
            if (stopping) return;
            Path folder = executable.getParent();
            player = new ProcessBuilder(executable.toString(), "-batchmode", "-force-d3d11", "-job-worker-count", "1",
                "-screen-fullscreen", "0", "-screen-width", "64", "-screen-height", "64",
                "-logFile", folder.resolve("bbsvfx-player.log").toString(), "-bbsPort",
                Integer.toString(server.getLocalPort()), "-bbsToken", token)
                .directory(folder.toFile()).redirectOutput(ProcessBuilder.Redirect.DISCARD)
                .redirectError(ProcessBuilder.Redirect.DISCARD).start();
            try
            {
                Socket socket = server.accept();
                try
                {
                    socket.setSoTimeout(5000);
                    socket.setTcpNoDelay(true);
                    var input = new DataInputStream(socket.getInputStream());
                    byte[] expected = token.getBytes(StandardCharsets.US_ASCII);
                    if (input.readInt() != PROTOCOL || input.readInt() != expected.length
                        || !MessageDigest.isEqual(expected, input.readNBytes(expected.length)) || stopping)
                    {
                        throw new IOException("Unity Player handshake failed");
                    }
                    session = new Session(socket, input, new DataOutputStream(socket.getOutputStream()));
                    BBSVfxAddon.LOGGER.info("Connected to the Unity VFX Player");
                }
                catch (IOException error)
                {
                    socket.close();
                    throw error;
                }
            }
            catch (IOException error)
            {
                closeTransport();
                throw error;
            }
        }
        catch (IOException error)
        {
            if (!stopping) BBSVfxAddon.LOGGER.warn("Unity VFX Player unavailable; using imported particles", error);
        }
        finally
        {
            accepting = null;
        }
    }

    private static byte[] exchange(Session current, String json, int colorLength)
    {
        try
        {
            byte[] payload = json.getBytes(StandardCharsets.UTF_8);
            current.out.writeInt(payload.length);
            current.out.write(payload);
            current.out.flush();
            int length = current.in.readInt();
            if (length == 0) return null;
            if (length != colorLength && length != colorLength * 2) throw new IOException("Unexpected Unity frame size: " + length);
            byte[] frame = new byte[length];
            current.in.readFully(frame);
            // An older Player can still answer the transport, but its color-only frame has no safe live depth.
            return length == colorLength * 2 ? frame : null;
        }
        catch (IOException error)
        {
            if (!stopping) BBSVfxAddon.LOGGER.warn("Unity VFX Player frame failed; using imported particles", error);
            closeTransport();
            return null;
        }
    }

    static void close()
    {
        stopping = true;
        try
        {
            if (accepting != null) accepting.close();
        }
        catch (IOException ignored)
        {}
        closeTransport();
        WORKER.shutdownNow();
    }

    private static void closeTransport()
    {
        Session current = session;
        session = null;
        Process process = player;
        player = null;
        try
        {
            if (current != null) current.socket.close();
        }
        catch (IOException ignored)
        {}
        if (process != null) process.destroy();
    }

    private record Session(Socket socket, DataInputStream in, DataOutputStream out) {}
}
