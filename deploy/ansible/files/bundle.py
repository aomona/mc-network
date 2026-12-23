"""Pack reviewed inputs on the controller and reconstruct them as the instance user."""
import hashlib
import json
from pathlib import Path
import os
import sys
import zipfile


def digest(data):
    return hashlib.sha256(data).hexdigest()


def pack(output, root, scopes, installed):
    entries = {}
    with zipfile.ZipFile(output, "w", zipfile.ZIP_DEFLATED) as archive:
        for name in ["enderpin.toml", "enderpin.lock", *scopes]:
            base = root / name
            for path in [base, *sorted(base.rglob("*"))]:
                key = path.relative_to(root).as_posix()
                if path.is_symlink() or ".." in Path(key).parts:
                    raise ValueError("invalid input path")
                if path.is_dir():
                    entries[key] = None
                    continue
                data = path.read_bytes()
                checksum = digest(data)
                entries[key] = [checksum, path.stat().st_mode & 0o111]
                if installed.get(key) != checksum:
                    archive.writestr("data/" + key, data)
        archive.writestr("index.json", json.dumps(entries))


def unpack(bundle, workspace, stage):
    with zipfile.ZipFile(bundle) as archive:
        index = json.loads(archive.read("index.json"))
        for key, entry in index.items():
            if Path(key).is_absolute() or ".." in Path(key).parts:
                raise ValueError("invalid bundle path")
            path = stage / key
            if entry is None:
                path.mkdir(parents=True, exist_ok=True)
                continue
            checksum, executable = entry
            member = "data/" + key
            data = archive.read(member) if member in archive.NameToInfo else (workspace / key).read_bytes()
            if digest(data) != checksum:
                raise ValueError("input changed during staging: " + key)
            path.parent.mkdir(parents=True, exist_ok=True)
            with path.open("xb") as stream:
                stream.write(data)
            path.chmod(0o600 | (executable & 0o111))
    (stage / "shared").mkdir(exist_ok=True)


if __name__ == "__main__":
    os.umask(0o077)
    if sys.argv[1] == "pack":
        request = json.load(sys.stdin)
        pack(Path(sys.argv[2]), Path(request["root"]), request["inputs"], request["installed"])
    elif sys.argv[1] == "unpack":
        unpack(*map(Path, sys.argv[2:]))
    else:
        raise ValueError("unknown action")
