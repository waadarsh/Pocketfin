#!/usr/bin/env python3
"""Checks on a PC what a Jellyfin server still does without its web client.

Usage: check-console-server.py <jellyfin server folder> <work folder> [port]

Runs the server twice from scratch, with the web client and with --nowebclient and no web client
folder, on 127.0.0.1 only,
sets each up through the API as Pocketfin does, adds a library with one generated clip, and plays it
as an app with its own interface would. Needs ffmpeg in the server folder or on PATH. Only the work
folder is written to, and only the two servers started here are stopped.
"""
import json
import os
import secrets
import shutil
import subprocess
import sys
import time
import urllib.error
import urllib.parse
import urllib.request

CLIENT = 'MediaBrowser Client="Pocketfin check", Device="PC", DeviceId="pocketfin-check", Version="1"'


class NoRedirect(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, *args):
        return None


OPEN = urllib.request.build_opener(NoRedirect)


def call(base, method, path, body=None, token=None, limit=None, client=CLIENT):
    """Status, headers and bytes. A refusal is an answer, not an exception."""
    headers = {"Authorization": client + (', Token="%s"' % token if token else "")}
    data = None
    if body is not None:
        data = json.dumps(body).encode()
        headers["Content-Type"] = "application/json"
    elif method == "POST":
        data = b""
    request = urllib.request.Request(base + path, data=data, headers=headers, method=method)
    try:
        with OPEN.open(request, timeout=120) as answer:
            return answer.status, answer.headers, answer.read(limit)
    except urllib.error.HTTPError as e:
        return e.code, e.headers, e.read(limit)


def ask(base, method, path, body=None, token=None, client=CLIENT):
    status, _, data = call(base, method, path, body, token, client=client)
    if status >= 300:
        raise RuntimeError("%s %s answered %d %s" % (method, path, status, data[:200]))
    return json.loads(data) if data[:1] in (b"{", b"[", b'"') or data in (b"true", b"false") else data


def check(results, name, run):
    try:
        results[name] = run()
    except Exception as e:  # each line of the report stands alone
        results[name] = "FAILED: %s" % e


def exercise(server, work, port, web):
    base = "http://127.0.0.1:%d" % port
    shutil.rmtree(work, ignore_errors=True)
    folders = {name: os.path.join(work, name) for name in ("data", "config", "cache", "log", "media")}
    for folder in folders.values():
        os.makedirs(folder)
    with open(os.path.join(folders["config"], "network.xml"), "w") as f:
        f.write("<?xml version=\"1.0\" encoding=\"utf-8\"?>\n<NetworkConfiguration>"
                "<InternalHttpPort>%d</InternalHttpPort><PublicHttpPort>%d</PublicHttpPort>"
                "<AutoDiscovery>false</AutoDiscovery><EnableUPnP>false</EnableUPnP>"
                "<LocalNetworkAddresses><string>127.0.0.1</string></LocalNetworkAddresses>"
                "</NetworkConfiguration>" % (port, port))
    ffmpeg = os.path.join(server, "ffmpeg.exe" if os.name == "nt" else "ffmpeg")
    if not os.path.isfile(ffmpeg):
        ffmpeg = shutil.which("ffmpeg")
    movie = os.path.join(folders["media"], "Check Clip (2020)")
    os.makedirs(movie)
    subprocess.run([ffmpeg, "-loglevel", "error", "-f", "lavfi", "-i", "testsrc=size=640x360:rate=25", "-f", "lavfi",
                    "-i", "sine", "-t", "20", "-c:v", "libx264", "-pix_fmt", "yuv420p", "-c:a", "aac",
                    os.path.join(movie, "Check Clip (2020).mp4")], check=True)

    exe = os.path.join(server, "jellyfin.exe" if os.name == "nt" else "jellyfin")
    command = [exe, "--datadir", folders["data"], "--configdir", folders["config"], "--cachedir", folders["cache"],
               "--logdir", folders["log"], "--ffmpeg", ffmpeg]
    if not web:
        # And no web client folder to be found, as after dropping it from the runtime altogether
        command += ["--nowebclient", "--webdir", os.path.join(work, "no-web-client")]
    output = open(os.path.join(work, "console.txt"), "w")
    process = subprocess.Popen(command, stdout=output, stderr=subprocess.STDOUT, cwd=work)
    results = {}
    try:
        deadline = time.time() + 180
        while True:
            try:
                status, _, data = call(base, "GET", "/System/Info/Public")
                # While it migrates, a stand-in answers on the port with less than this
                if status == 200 and b'"Version"' in data and call(base, "GET", "/health")[2] == b"Healthy":
                    break
            except OSError:
                pass
            if process.poll() is not None or time.time() > deadline:
                raise RuntimeError("the server did not start; see " + output.name)
            time.sleep(1)
        info = json.loads(data)
        results["server version"] = info["Version"]
        results["health"] = call(base, "GET", "/health")[2].decode()

        def page(path):
            status, headers, data = call(base, "GET", path, limit=4000)
            where = headers.get("Location")
            title = data.split(b"<title>")[1].split(b"</title>")[0].decode() if b"<title>" in data else ""
            return "%d%s%s" % (status, " -> " + where if where else "", " '%s'" % title if title else "")

        for path in ("/", "/web/", "/web/index.html", "/web/manifest.json", "/web/config.json",
                     "/api-docs/swagger/index.html"):
            check(results, "GET " + path, lambda: page(path))

        # First-time setup, with no page involved
        password = secrets.token_hex(8)

        def setup():
            languages = len(ask(base, "GET", "/Localization/Cultures"))
            configuration = ask(base, "GET", "/Startup/Configuration")
            configuration.update(ServerName="Check", PreferredMetadataLanguage="en", MetadataCountryCode="IN")
            ask(base, "POST", "/Startup/Configuration", configuration)
            ask(base, "GET", "/Startup/User")
            ask(base, "POST", "/Startup/User", {"Name": "check", "Password": password})
            ask(base, "POST", "/Startup/Complete")
            done = ask(base, "GET", "/System/Info/Public")["StartupWizardCompleted"]
            return "done=%s, %d languages offered" % (done, languages)

        check(results, "setup through the API", setup)
        signed = ask(base, "POST", "/Users/AuthenticateByName", {"Username": "check", "Pw": password})
        token, user = signed["AccessToken"], signed["User"]["Id"]
        results["sign in with name and password"] = "ok"

        def admin():
            ask(base, "POST", "/Auth/Keys?app=Pocketfin", token=token)
            key = ask(base, "GET", "/Auth/Keys", token=token)["Items"][0]["AccessToken"]
            config = ask(base, "GET", "/System/Configuration", token=key)
            config["QuickConnectAvailable"] = True
            ask(base, "POST", "/System/Configuration", config, key)
            plugins = ask(base, "GET", "/Plugins", token=key)
            ask(base, "GET", "/ScheduledTasks", token=key)
            return "key, configuration, %d plugins, tasks: ok" % len(plugins)

        check(results, "native admin calls", admin)

        def quick_connect():
            # Another device, or signing it in would end this one's sign-in
            tv = CLIENT.replace("pocketfin-check", "pocketfin-check-tv")
            started = ask(base, "POST", "/QuickConnect/Initiate", client=tv)
            ask(base, "POST", "/QuickConnect/Authorize?code=%s&userId=%s" % (started["Code"], user), token=token)
            ask(base, "POST", "/Users/AuthenticateWithQuickConnect", {"Secret": started["Secret"]}, client=tv)
            return "ok"

        check(results, "Quick Connect", quick_connect)
        ask(base, "POST", "/Library/VirtualFolders?name=Movies&collectionType=movies&refreshLibrary=true",
            {"LibraryOptions": {"PathInfos": [{"Path": folders["media"]}]}}, token)
        item = None
        deadline = time.time() + 120
        while item is None and time.time() < deadline:
            found = ask(base, "GET", "/Items?userId=%s&recursive=true&includeItemTypes=Movie&fields=MediaSources"
                        % user, token=token)["Items"]
            item = found[0] if found and found[0].get("MediaSources") else None
            time.sleep(2)
        results["library scan finds the clip"] = "ok" if item else "FAILED: nothing found in two minutes"
        if item:
            source = item["MediaSources"][0]["Id"]

            def direct():
                status, headers, data = call(base, "GET", "/Videos/%s/stream?static=true&mediaSourceId=%s"
                                             % (item["Id"], source), token=token, limit=65536)
                return "%d %s, %d bytes read" % (status, headers.get("Content-Type"), len(data))

            def transcode():
                playing = "/Videos/%s/master.m3u8?%s" % (item["Id"], urllib.parse.urlencode(dict(
                    mediaSourceId=source, deviceId="pocketfin-check", playSessionId="check", videoCodec="h264",
                    audioCodec="aac", videoBitRate=300000, audioBitRate=64000, segmentContainer="ts")))
                path = playing
                for _ in range(3):  # master list, media list, first segment
                    status, _, data = call(base, "GET", path, token=token)
                    if status != 200:
                        raise RuntimeError("%d for %s" % (status, path.split("?")[0]))
                    if data.startswith(b"#EXTM3U"):
                        name = next(line for line in data.decode().splitlines() if line and not line.startswith("#"))
                        path = urllib.parse.urljoin(path, name)
                call(base, "DELETE", "/Videos/ActiveEncodings?deviceId=pocketfin-check&playSessionId=check",
                     token=token)
                return "first segment, %d bytes" % len(data)

            def watched():
                ask(base, "POST", "/Sessions/Playing", {"ItemId": item["Id"]}, token)
                ask(base, "POST", "/Sessions/Playing/Stopped",
                    {"ItemId": item["Id"], "PositionTicks": 100000000}, token)
                return "ok"

            check(results, "direct play", direct)
            check(results, "transcoded play (HLS)", transcode)
            check(results, "playback reporting", watched)

        def socket():
            import base64
            import socket as sockets
            with sockets.create_connection(("127.0.0.1", port), 10) as s:
                s.sendall(("GET /socket?ApiKey=%s&deviceId=pocketfin-check HTTP/1.1\r\nHost: 127.0.0.1:%d\r\n"
                           "Upgrade: websocket\r\nConnection: Upgrade\r\nSec-WebSocket-Version: 13\r\n"
                           "Sec-WebSocket-Key: %s\r\n\r\n"
                           % (token, port, base64.b64encode(os.urandom(16)).decode())).encode())
                return s.recv(200).split(b"\r\n")[0].decode()

        check(results, "live socket", socket)
    finally:
        process.terminate()
        process.wait(60)
        output.close()
    return results


def main(args):
    if len(args) < 2:
        sys.exit(__doc__)
    server, work = os.path.abspath(args[0]), os.path.abspath(args[1])
    port = int(args[2]) if len(args) > 2 else 18096
    with_web = exercise(server, os.path.join(work, "web"), port, True)
    without = exercise(server, os.path.join(work, "noweb"), port + 1, False)
    print("%-34s | %-52s | %s" % ("check", "with web client", "--nowebclient"))
    for name in list(with_web) + [n for n in without if n not in with_web]:
        print("%-34s | %-52s | %s" % (name, with_web.get(name, "-"), without.get(name, "-")))


if __name__ == "__main__":
    main(sys.argv[1:])
