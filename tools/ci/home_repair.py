"""Fabric 1.21.1 dedicated-server checks for home repair after a blast."""

import sys
import time
from pathlib import Path

from serene_seasons import download, install_loader, running


HOME = (
    '{Tags:["ci_repair"],"Дом":{"ступень":"ДОМ",x:8.0d,z:8.0d,"низ":100,"верх":106,'
    '"углыX":[I;1082130432,1094713344,1094713344,1082130432],'
    '"углыZ":[I;1082130432,1082130432,1094713344,1094713344]}}'
)


def boot(directory, jar):
    mods = directory / "mods"
    mods.mkdir(parents=True, exist_ok=True)
    target = mods / "mcfriend.jar"
    if not target.exists():
        target.write_bytes(Path(jar).read_bytes())
    api = "0.116.15+1.21.1"
    fabric = mods / "fabric-api.jar"
    if not fabric.exists():
        download(f"https://maven.fabricmc.net/net/fabricmc/fabric-api/fabric-api/{api}/fabric-api-{api}.jar", fabric)
    (directory / "eula.txt").write_text("eula=true\n", encoding="ascii")
    (directory / "server.properties").write_text(
        "online-mode=false\nserver-ip=127.0.0.1\nserver-port=0\nlevel-type=flat\n"
        "view-distance=4\nsimulation-distance=5\nspawn-monsters=false\n",
        encoding="ascii",
    )
    command = install_loader(directory, "fabric-1.21.1", "java")
    command.insert(1, "-Dmcfriend.repairAcceptance=true")
    return command


def say(server, text):
    server.send(f"say {text}")


def wait_marker(server, marker, seconds=40):
    server.await_log(marker, seconds)


def wait_snapshot(server):
    deadline = time.monotonic() + 40
    while time.monotonic() < deadline and server.process.poll() is None:
        log = server.log.read_text(encoding="utf-8", errors="replace")
        if "CI_REPAIR_SNAPSHOT_FAIL" in log:
            raise RuntimeError("Repair snapshot did not capture the home")
        if "CI_REPAIR_SNAPSHOT" in log:
            return
        time.sleep(0.5)
    raise RuntimeError("Server did not report CI_REPAIR_SNAPSHOT")


def wait_scan(server):
    deadline = time.monotonic() + 40
    while time.monotonic() < deadline and server.process.poll() is None:
        log = server.log.read_text(encoding="utf-8", errors="replace")
        if "CI_REPAIR_SCAN_EMPTY" in log:
            raise RuntimeError("Repair scan found no damaged home blocks")
        if "CI_REPAIR_SCAN " in log:
            return
        time.sleep(0.5)
    raise RuntimeError("Server did not report CI_REPAIR_SCAN")


def status(server):
    before = server.log.read_text(encoding="utf-8", errors="replace").count("CI_REPAIR_STATUS ")
    server.send("mcfriend_repair status")
    deadline = time.monotonic() + 10
    while time.monotonic() < deadline and server.process.poll() is None:
        log = server.log.read_text(encoding="utf-8", errors="replace")
        if log.count("CI_REPAIR_STATUS ") > before:
            line = [row for row in log.splitlines() if "CI_REPAIR_STATUS " in row][-1]
            return line.split("CI_REPAIR_STATUS ", 1)[1]
        time.sleep(0.5)
    raise RuntimeError("Server did not report CI_REPAIR_STATUS")


def parse_status(line):
    data = {}
    for part in line.split():
        if "=" in part:
            key, value = part.split("=", 1)
            data[key] = value
    return data


def setup_world(server):
    server.send("forceload add 0 0")
    server.condition("if loaded 8 101 8", "CI_REPAIR_CHUNK")
    server.send("gamerule doMobSpawning false")
    server.send("gamerule mobGriefing true")
    server.send("fill 2 88 2 14 98 14 minecraft:stone")
    server.send("fill 4 99 4 12 99 12 minecraft:dirt")
    server.send("fill 4 100 4 12 100 12 minecraft:dirt")
    server.send("fill 4 101 4 12 105 12 minecraft:air")
    server.send("fill 6 101 6 10 102 6 minecraft:cobblestone")
    server.send("setblock 5 101 8 minecraft:chest")
    server.send("setblock 11 100 8 minecraft:farmland")
    server.send(f'summon mcfriend:borya 8.5 101 10.5 {HOME}')
    server.condition("if entity @e[type=mcfriend:borya,tag=ci_repair]", "CI_REPAIR_BORYA")


def wait_remaining(server, expected, seconds=120):
    deadline = time.monotonic() + seconds
    last = ""
    while time.monotonic() < deadline:
        last = status(server)
        data = parse_status(last)
        if int(data.get("remaining", "-1")) == expected:
            return data
        time.sleep(2)
    raise RuntimeError(f"Repair remaining did not reach {expected}: {last}")


def scenario_wall(server):
    setup_world(server)
    server.send("mcfriend_repair snapshot")
    wait_snapshot(server)
    server.send("summon minecraft:tnt 8.5 101 5.2 {Fuse:40}")
    time.sleep(5)
    server.condition(
        "if entity @e[type=mcfriend:borya,tag=ci_repair,x=0,y=88,z=0,dx=16,dy=24,dz=16]",
        "CI_REPAIR_STANDING",
    )
    if "без сознания" in server.log.read_text(encoding="utf-8", errors="replace"):
        raise RuntimeError("Borya fell unconscious after the blast")
    server.send("mcfriend_repair scan")
    wait_scan(server)
    data = parse_status(status(server))
    if int(data["structure"]) < 1:
        raise RuntimeError(f"Blast near the wall left no structure damage: {data}")
    bounds = data["bounds"]
    server.send("mcfriend_repair give cobblestone 64")
    server.send("mcfriend_repair give dirt 64")
    server.send("mcfriend_repair accept")
    wait_marker(server, "CI_REPAIR_ACCEPT")
    done = wait_remaining(server, 0)
    if int(done["spent"]) < 1:
        raise RuntimeError(f"Repair spent no blocks: {done}")
    if done.get("accepted") != "false":
        raise RuntimeError(f"Finished repair stayed accepted: {done}")
    server.condition("if block 8 101 6 minecraft:cobblestone", "CI_REPAIR_WALL_OK")
    print("CI_REPAIR_WALL_SCENARIO", bounds, done)


def scenario_partial(directory, jar):
    command = boot(directory, jar)
    with running(directory, command, "partial") as server:
        setup_world(server)
        server.send("mcfriend_repair snapshot")
        wait_snapshot(server)
        server.send("setblock 7 101 6 minecraft:air")
        server.send("setblock 8 101 6 minecraft:air")
        server.send("setblock 9 101 6 minecraft:air")
        server.send("mcfriend_repair scan")
        wait_scan(server)
        before = parse_status(status(server))
        if int(before["remaining"]) < 3:
            raise RuntimeError(f"Partial setup missed wall holes: {before}")
        server.send("mcfriend_repair give cobblestone 1")
        server.send("mcfriend_repair accept")
        wait_marker(server, "CI_REPAIR_ACCEPT")
        partial = wait_remaining(server, int(before["remaining"]) - 1, 60)
        if int(partial["spent"]) != 1:
            raise RuntimeError(f"Partial repair spent {partial}")
        print("CI_REPAIR_PARTIAL_OK", partial)


def scenario_crater_blocked(directory, jar):
    command = boot(directory, jar)
    with running(directory, command, "crater") as server:
        setup_world(server)
        server.send("mcfriend_repair snapshot")
        wait_snapshot(server)
        server.send("setblock 8 99 8 minecraft:air")
        server.send("setblock 8 101 6 minecraft:air")
        server.send("setblock 8 99 8 minecraft:bedrock")
        server.send("mcfriend_repair scan")
        wait_scan(server)
        server.send("mcfriend_repair give cobblestone 8")
        server.send("mcfriend_repair give dirt 8")
        server.send("mcfriend_repair accept")
        wait_marker(server, "CI_REPAIR_ACCEPT")
        deadline = time.monotonic() + 60
        while time.monotonic() < deadline:
            server.send("execute if block 8 101 6 minecraft:cobblestone run say CI_REPAIR_WALL_WHILE_CRATER")
            log = server.log.read_text(encoding="utf-8", errors="replace")
            if "CI_REPAIR_WALL_WHILE_CRATER" in log:
                print("CI_REPAIR_CRATER_BLOCKED_OK")
                return
            time.sleep(2)
        raise RuntimeError("Wall repair stopped because the crater was blocked")


def scenario_player_block(directory, jar):
    command = boot(directory, jar)
    with running(directory, command, "player-block") as server:
        setup_world(server)
        server.send("mcfriend_repair snapshot")
        wait_snapshot(server)
        server.send("setblock 8 101 6 minecraft:air")
        server.send("setblock 9 101 6 minecraft:air")
        server.send("mcfriend_repair scan")
        wait_scan(server)
        server.send("setblock 8 101 6 minecraft:oak_planks")
        server.send("mcfriend_repair give cobblestone 8")
        server.send("mcfriend_repair accept")
        wait_marker(server, "CI_REPAIR_ACCEPT")
        done = wait_remaining(server, 0, 60)
        if done.get("accepted") != "false":
            raise RuntimeError(f"Finished repair stayed accepted: {done}")
        server.condition("if block 8 101 6 minecraft:oak_planks", "CI_REPAIR_PLAYER_BLOCK_KEPT")
        server.condition("if block 9 101 6 minecraft:cobblestone", "CI_REPAIR_OTHER_WALL_OK")
        print("CI_REPAIR_PLAYER_BLOCK_OK")


def scenario_pause_restart(directory, jar):
    command = boot(directory, jar)
    with running(directory, command, "pause-before") as server:
        setup_world(server)
        server.send("mcfriend_repair snapshot")
        wait_snapshot(server)
        server.send("setblock 7 101 6 minecraft:air")
        server.send("setblock 8 101 6 minecraft:air")
        server.send("mcfriend_repair scan")
        wait_scan(server)
        server.send("mcfriend_repair give cobblestone 8")
        server.send("mcfriend_repair accept")
        wait_marker(server, "CI_REPAIR_ACCEPT")
        server.send("mcfriend_repair pause")
        wait_marker(server, "CI_REPAIR_PAUSE")
        paused = parse_status(status(server))
        if paused.get("paused") != "true" or int(paused["remaining"]) < 1:
            raise RuntimeError(f"Pause did not keep the job: {paused}")
    with running(directory, command, "pause-after") as server:
        server.condition("if entity @e[type=mcfriend:borya,tag=ci_repair]", "CI_REPAIR_RELOADED")
        restored = parse_status(status(server))
        if restored.get("paused") != "true" or int(restored["remaining"]) < 1:
            raise RuntimeError(f"Restart lost the unfinished repair: {restored}")
        server.send("mcfriend_repair resume")
        wait_marker(server, "CI_REPAIR_RESUME")
        done = wait_remaining(server, 0, 60)
        if done.get("accepted") != "false":
            raise RuntimeError(f"Finished repair stayed accepted: {done}")
        print("CI_REPAIR_PAUSE_RESTART_OK", restored)


def scenario_state_and_crater(directory, jar):
    command = boot(directory, jar)
    with running(directory, command, "state-crater") as server:
        setup_world(server)
        server.send("fill 4 97 4 12 98 12 minecraft:dirt")
        server.send("setblock 8 101 7 minecraft:oak_stairs[facing=east]")
        server.send("mcfriend_repair snapshot")
        wait_snapshot(server)
        server.send("setblock 8 101 7 minecraft:air")
        server.send("setblock 8 97 8 minecraft:air")
        server.send("mcfriend_repair scan")
        wait_scan(server)
        data = parse_status(status(server))
        if int(data["crater"]) < 1:
            raise RuntimeError(f"Deep crater was not captured: {data}")
        server.send("mcfriend_repair give oak_stairs 4")
        server.send("mcfriend_repair give dirt 8")
        server.send("mcfriend_repair accept")
        wait_marker(server, "CI_REPAIR_ACCEPT")
        done = wait_remaining(server, 0, 60)
        if done.get("accepted") != "false":
            raise RuntimeError(f"Finished repair stayed accepted: {done}")
        server.condition("if block 8 101 7 minecraft:oak_stairs[facing=east]", "CI_REPAIR_STAIRS_OK")
        server.condition("if block 8 97 8 minecraft:dirt", "CI_REPAIR_DEEP_CRATER_OK")
        print("CI_REPAIR_STATE_CRATER_OK", data, done)


def scenario_accepted_restart(directory, jar):
    command = boot(directory, jar)
    with running(directory, command, "accepted-before") as server:
        setup_world(server)
        server.send("mcfriend_repair snapshot")
        wait_snapshot(server)
        server.send("setblock 7 101 6 minecraft:air")
        server.send("setblock 8 101 6 minecraft:air")
        server.send("mcfriend_repair scan")
        wait_scan(server)
        server.send("mcfriend_repair give cobblestone 8")
        server.send("mcfriend_repair accept")
        wait_marker(server, "CI_REPAIR_ACCEPT")
        accepted = parse_status(status(server))
        if accepted.get("accepted") != "true" or int(accepted["remaining"]) < 1:
            raise RuntimeError(f"Accept did not start the job: {accepted}")
    with running(directory, command, "accepted-after") as server:
        server.condition("if entity @e[type=mcfriend:borya,tag=ci_repair]", "CI_REPAIR_ACCEPTED_RELOADED")
        restored = parse_status(status(server))
        if restored.get("accepted") != "true" or restored.get("paused") == "true" or int(restored["remaining"]) < 1:
            raise RuntimeError(f"Restart dropped the accepted repair deadline: {restored}")
        done = wait_remaining(server, 0, 60)
        if done.get("accepted") != "false":
            raise RuntimeError(f"Finished repair stayed accepted: {done}")
        print("CI_REPAIR_ACCEPTED_RESTART_OK", restored, done)


def scenario_bounds(directory, jar):
    command = boot(directory, jar)
    with running(directory, command, "bounds") as server:
        setup_world(server)
        server.send("setblock 8 101 6 minecraft:chest")
        server.send("mcfriend_repair snapshot")
        wait_snapshot(server)
        server.send("setblock 8 101 6 minecraft:air")
        server.send("setblock 9 101 6 minecraft:air")
        server.send("setblock 3 101 6 minecraft:air")
        server.send("mcfriend_repair scan")
        wait_scan(server)
        data = parse_status(status(server))
        bounds = data["bounds"]
        min_x, min_y, min_z, max_x, max_y, max_z = [
            int(v) for part in bounds.split(":") for v in part.split(",")
        ]
        if min_x < 4 or max_x > 12 or min_z < 4 or max_z > 12:
            raise RuntimeError(f"Confirmed zone left the home: {bounds}")
        server.send("mcfriend_repair give cobblestone 8")
        before = 8
        server.send("mcfriend_repair accept")
        wait_marker(server, "CI_REPAIR_ACCEPT")
        done = wait_remaining(server, 0, 60)
        if done.get("accepted") != "false":
            raise RuntimeError(f"Finished repair stayed accepted: {done}")
        if int(done["spent"]) > before:
            raise RuntimeError(f"Repair spent more blocks than given: {done}")
        server.condition("unless block 3 101 6 minecraft:cobblestone", "CI_REPAIR_OUTSIDE_UNTOUCHED")
        print("CI_REPAIR_BOUNDS_OK", bounds, done)


def main():
    jar = sys.argv[1]
    root = Path(sys.argv[2])
    root.mkdir(parents=True, exist_ok=True)
    wall = root / "wall"
    wall.mkdir()
    command = boot(wall, jar)
    with running(wall, command, "wall") as server:
        scenario_wall(server)
    scenario_partial(root / "partial", jar)
    scenario_crater_blocked(root / "crater", jar)
    scenario_player_block(root / "player-block", jar)
    scenario_pause_restart(root / "pause", jar)
    scenario_state_and_crater(root / "state-crater", jar)
    scenario_accepted_restart(root / "accepted-restart", jar)
    scenario_bounds(root / "bounds", jar)
    print("CI_HOME_REPAIR_OK")


if __name__ == "__main__":
    main()
