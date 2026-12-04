"""CI smoke test: clean Stop and application-death EOF reach the child."""
import select
from pathlib import Path
import subprocess
import sys
import tempfile
import struct

supervisor = str(Path(sys.argv[1]).resolve())
with tempfile.TemporaryDirectory() as directory:
    child = Path(directory) / "child.py"
    child.write_text("import signal,time,sys\nassert sys.stdin.buffer.read(4)==bytes(4)\nsignal.signal(signal.SIGINT, lambda *_: sys.exit(0))\nprint('READY', flush=True)\nwhile True: time.sleep(0.1)\n")
    for eof in (False, True):
        process = subprocess.Popen([supervisor, sys.executable, str(child)],
                                   stdin=subprocess.PIPE, stdout=subprocess.PIPE,
                                   stderr=subprocess.PIPE, text=True)
        try:
            process.stdin.write("\u0000" * 4)
            process.stdin.flush()
            assert select.select([process.stdout], [], [], 5)[0], "Child did not start"
            assert process.stdout.readline().strip() == "READY"
            if not eof:
                process.stdin.write("stop\n")
                process.stdin.flush()
            process.stdin.close()
            assert process.wait(timeout=10) == 0, process.stderr.read()
        finally:
            if process.poll() is None:
                process.kill()
                process.wait()
print("Supervisor Stop/EOF tests passed")

# Rejected credential input must never start an executable.
for frame in (struct.pack("<I", 16385), b"\x03\x00\x00\x00x", b"\x00"):
    result = subprocess.run([supervisor, "/bin/echo", "UNEXPECTED_START"], input=frame, capture_output=True, timeout=5)
    assert result.returncode == 65, result
    assert b"UNEXPECTED_START" not in result.stdout

with tempfile.TemporaryDirectory() as directory:
    child = Path(directory) / "credentials.py"
    child.write_text("import struct,sys\nn=struct.unpack('<I',sys.stdin.buffer.read(4))[0]\nassert sys.stdin.buffer.read(n).decode()=='  test é  '\nassert sys.stdin.buffer.read()==b''\nprint('FRAME_OK',flush=True)\n")
    payload = "  test é  ".encode()
    process = subprocess.Popen([supervisor, sys.executable, str(child)], stdin=subprocess.PIPE, stdout=subprocess.PIPE, stderr=subprocess.PIPE)
    try:
        process.stdin.write(struct.pack("<I",len(payload))+payload); process.stdin.flush()
        assert process.wait(timeout=5) == 0, process.stderr.read()
        assert process.stdout.read().strip() == b"FRAME_OK"
    finally:
        process.stdin.close()
        if process.poll() is None:
            process.kill(); process.wait()
print("Supervisor credential framing tests passed")

# Same-process pause/resume keeps credentials in the child. EOF/Stop must also
# resume a stopped group before SIGINT so the existing clean shutdown still works.
import os
import signal
import time
with tempfile.TemporaryDirectory() as directory:
    child = Path(directory) / "paused.py"
    child.write_text("import os,signal,time,sys\nassert sys.stdin.buffer.read(4)==bytes(4)\nsignal.signal(signal.SIGINT, lambda *_: sys.exit(0))\nprint(os.getpid(),flush=True)\nwhile True: time.sleep(0.05)\n")
    for eof in (False, True):
        process = subprocess.Popen([supervisor, sys.executable, str(child)], stdin=subprocess.PIPE,
                                   stdout=subprocess.PIPE, stderr=subprocess.PIPE)
        try:
            process.stdin.write(bytes(4)); process.stdin.flush()
            assert select.select([process.stdout], [], [], 5)[0]
            pid = int(process.stdout.readline())
            os.killpg(pid, signal.SIGSTOP)
            deadline = time.monotonic() + 3
            while not Path(f"/proc/{pid}/status").read_text().split("State:",1)[1].lstrip().startswith("T"):
                assert time.monotonic() < deadline
                time.sleep(0.01)
            assert process.poll() is None
            os.killpg(pid, signal.SIGCONT)
            time.sleep(0.05)
            assert Path(f"/proc/{pid}").exists(), "Resume must keep the same process"
            os.killpg(pid, signal.SIGSTOP)
            if not eof:
                process.stdin.write(b"stop\n"); process.stdin.flush()
            process.stdin.close()
            assert process.wait(timeout=10) == 0, process.stderr.read()
            assert not Path(f"/proc/{pid}").exists()
        finally:
            if process.poll() is None:
                process.kill(); process.wait()
print("Supervisor pause/resume and suspended Stop/EOF tests passed")

# Android recovery uses the actual Rust flock ABI, never PID existence alone.
import fcntl
with tempfile.TemporaryDirectory() as directory:
    root = Path(directory)
    work = root / "mainnet"
    accounts = work / "ledger-accounts"
    accounts.mkdir(parents=True)
    other_network = root / "devnet" / "ledger-accounts"
    other_network.mkdir(parents=True)
    other_file = other_network / "123-1.accounts"
    other_file.write_bytes(b"other network")
    key = work / "producer-key.json"
    key.write_bytes(b"preserve encrypted key")
    frontier = work / "frontier"
    frontier.mkdir()
    checkpoint = frontier / "checkpoint"
    checkpoint.write_bytes(b"preserve chain")
    child = root / "recovery-child.py"
    child.write_text("import signal,time,sys\nassert sys.stdin.buffer.read(4)==bytes(4)\nsignal.signal(signal.SIGINT, lambda *_: sys.exit(0))\nprint('READY',flush=True)\nwhile True: time.sleep(0.05)\n")

    def recovery(expected, selected=work, frame=bytes(4)):
        process = subprocess.Popen([supervisor, sys.executable, str(child),
            "--android-credentials-stdin", "--work-dir", str(selected)],
            stdin=subprocess.PIPE, stdout=subprocess.PIPE, stderr=subprocess.PIPE)
        try:
            process.stdin.write(frame)
            process.stdin.flush()
            if expected == 0:
                assert select.select([process.stdout], [], [], 5)[0], "Recovery child did not start"
                assert process.stdout.readline().strip() == b"READY", process.stderr.read()
            process.stdin.close()
            assert process.wait(timeout=10) == expected, process.stderr.read()
            return process.stderr.read()
        finally:
            if process.poll() is None:
                process.kill()
                process.wait()

    # A real live process PID in a stale filename must not block recovery.
    stale = accounts / f"{os.getpid()}-1.accounts"
    stale.write_bytes(b"abandoned transient ledger")
    lock = accounts / "LOCK"
    with lock.open("w+b") as owner:
        inode = lock.stat().st_ino
        owner.write(b"keep lock inode")
        owner.flush()
        fcntl.flock(owner, fcntl.LOCK_EX | fcntl.LOCK_NB)
        recovery(73)
        assert stale.read_bytes() == b"abandoned transient ledger"
        assert lock.stat().st_ino == inode
        fcntl.flock(owner, fcntl.LOCK_UN)
    for name in ("notes.accounts", "1-.accounts", "1-1.accounts.bak", "4294967296-1.accounts", "1-18446744073709551616.accounts"):
        (accounts / name).write_bytes(b"unrelated")
    (accounts / "2-2.accounts").mkdir()
    outside = root / "outside"
    outside.write_bytes(b"outside")
    (accounts / "3-3.accounts").symlink_to(outside)
    hardlink = accounts / "4-4.accounts"
    os.link(outside, hardlink)
    recovery(73)  # Refuse hard-linked account files, never alter their target.
    assert outside.read_bytes() == b"outside"
    hardlink.unlink()
    stale.write_bytes(b"abandoned transient ledger")
    recovery(65, frame=b"\x03\x00\x00\x00x")
    assert stale.exists(), "Rejected credentials must not trigger recovery"
    output = recovery(0)
    assert b"Recovered" in output
    assert not stale.exists()
    assert lock.stat().st_ino == inode and lock.read_bytes() == b"keep lock inode"
    assert (accounts / "notes.accounts").read_bytes() == b"unrelated"
    assert (accounts / "2-2.accounts").is_dir()
    assert (accounts / "3-3.accounts").is_symlink()
    assert outside.read_bytes() == b"outside"
    assert key.read_bytes() == b"preserve encrypted key"
    assert checkpoint.read_bytes() == b"preserve chain"
    assert other_file.read_bytes() == b"other network"
    recovery(0)  # Idempotent, including with unrelated files left in place.
    work_link = root / "work-link"
    work_link.symlink_to(work, target_is_directory=True)
    recovery(73, selected=work_link)
    redirected = root / "redirected"
    redirected.mkdir()
    (redirected / "ledger-accounts").symlink_to(accounts, target_is_directory=True)
    recovery(73, selected=redirected)
print("Supervisor exclusive-lock ledger recovery and preservation tests passed")
