"""Exercise the real gateway and nine independently managed JVM workers with the Java SDK."""
import os
import pathlib
import subprocess
import sys
import tempfile
import time
import urllib.request

ROOT = pathlib.Path(__file__).resolve().parents[1]
SERVER = ROOT / "server/target/my-open-world-server.jar"
DESKTOP = ROOT / "client-desktop/target/my-open-world-desktop.jar"
JAVA = os.environ.get("JAVA", "java")


def main():
    """Start the isolated demo, run its wire test, and stop all child processes."""
    with tempfile.TemporaryDirectory() as working:
        processes = []
        output = pathlib.Path(working)
        try:
            def worker(index):
                log = (output / f"worker-{index}.log").open("a")
                with log:
                    process = subprocess.Popen(
                        [JAVA, "-XX:ActiveProcessorCount=2", "-Xmx80m", "-jar", str(SERVER),
                         "worker", str(8101 + index), str(index)],
                        stdout=log, stderr=subprocess.STDOUT)
                processes.append(process)
                return process

            workers = [worker(index) for index in range(9)]
            with (output / "gateway.log").open("w") as log:
                gateway = subprocess.Popen(
                    [JAVA, "-XX:ActiveProcessorCount=2", "-Xmx384m", "-jar", str(SERVER)],
                    env={**os.environ, "WORLD_WORKERS": "local"}, cwd=working,
                    stdout=log, stderr=subprocess.STDOUT)
            processes.append(gateway)
            for _ in range(80):
                if gateway.poll() is not None:
                    raise RuntimeError("Gateway exited")
                try:
                    with urllib.request.urlopen("http://127.0.0.1:8105/health", timeout=1):
                        if "[STATE] RUNNING" in (output / "gateway.log").read_text():
                            break
                except OSError:
                    pass
                time.sleep(0.25)

            with subprocess.Popen(
                    [JAVA, "--class-path", str(DESKTOP), str(ROOT / "scripts/WireSmoke.java")],
                    text=True, stdin=subprocess.PIPE, stdout=subprocess.PIPE) as test:
                for line in test.stdout:
                    print(line, end="", flush=True)
                    if line.strip() == "STOP_ZONE":
                        workers[5].terminate()
                        workers[5].wait(timeout=8)
                    elif line.strip() == "START_ZONE":
                        workers[5] = worker(5)
                if test.wait(timeout=10) != 0:
                    raise RuntimeError("Gateway wire test failed")
        except Exception:
            for log in sorted(output.glob("*.log")):
                print(log.name, log.read_text()[-8000:], file=sys.stderr)
            raise
        finally:
            for process in reversed(processes):
                if process.poll() is None:
                    process.terminate()
            for process in processes:
                try:
                    process.wait(timeout=5)
                except subprocess.TimeoutExpired:
                    process.kill()
                    process.wait()


if __name__ == "__main__":
    main()
