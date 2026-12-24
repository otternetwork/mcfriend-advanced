"""Forge 1.20.1 dedicated-server checks for crafting orders: a recipe cycle, a piston with planks made on the way,
and a restart while iron is in the furnace. The scenarios live in the probe mod (CraftOrderTest)."""

import argparse
import shutil
import time
from pathlib import Path

from serene_seasons import install_loader, running


def scenario(server, name, marker, seconds=150):
    passed = f"CI_CRAFT_ORDER_{marker}_OK"
    failed = f"CI_CRAFT_ORDER_FAILED {marker}"
    server.send(f"mcfriend_craft_order_test {name}")
    deadline = time.monotonic() + seconds
    while time.monotonic() < deadline and server.process.poll() is None:
        text = server.log.read_text(encoding="utf-8", errors="replace")
        if passed in text:
            print(passed)
            return
        if failed in text:
            raise RuntimeError(next(line for line in text.splitlines() if failed in line))
        time.sleep(0.5)
    raise RuntimeError(f"Server did not report {passed}")


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("jar", type=Path)
    parser.add_argument("probe", type=Path)
    parser.add_argument("directory", type=Path)
    args = parser.parse_args()
    directory = args.directory.resolve()
    (directory / "mods").mkdir(parents=True, exist_ok=True)
    (directory / "eula.txt").write_text("eula=true\n", encoding="ascii")
    (directory / "server.properties").write_text(
        "online-mode=false\nserver-ip=127.0.0.1\nlevel-type=flat\n"
        "view-distance=4\nsimulation-distance=5\nspawn-monsters=false\n",
        encoding="ascii",
    )
    shutil.copyfile(args.jar, directory / "mods" / "mcfriend.jar")
    shutil.copyfile(args.probe, directory / "mods" / "mcfriend-probe.jar")
    command = install_loader(directory, "forge-1.20.1", "java")
    with running(directory, command, "orders") as server:
        scenario(server, "cycle", "CYCLE")
        scenario(server, "piston", "PISTON")
        scenario(server, "blocks", "BLOCKS")
        scenario(server, "prepare", "PREPARED")
    # Stopping saves the world with the raw iron still in the furnace; the order has to pick it up again.
    with running(directory, command, "orders-restart") as server:
        scenario(server, "verify", "RESUMED")


if __name__ == "__main__":
    main()
