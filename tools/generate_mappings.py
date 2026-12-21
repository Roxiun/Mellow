#!/usr/bin/env python3
"""Regenerate MCP development names over Calamus gen2; run from the repository root."""
import csv
import io
import re
import subprocess
import zipfile
from pathlib import Path

ROOT = Path("build/mapping-inputs")
INPUTS = {
    "mcp-srg.zip": "https://maven.minecraftforge.net/de/oceanlabs/mcp/mcp/1.8.9/mcp-1.8.9-srg.zip",
    "mcp-names.zip": "https://maven.minecraftforge.net/de/oceanlabs/mcp/mcp_stable/22-1.8.9/mcp_stable-22-1.8.9.zip",
    "calamus.jar": "https://maven.ornithemc.net/releases/net/ornithemc/calamus-intermediary-gen2/1.8.9/calamus-intermediary-gen2-1.8.9-v2.jar",
}


def main() -> None:
    ROOT.mkdir(parents=True, exist_ok=True)
    for filename, url in INPUTS.items():
        dest = ROOT / filename
        if not dest.is_file():
            subprocess.run(["curl", "--fail", "--location", url, "--output", str(dest)], check=True)

    with zipfile.ZipFile(ROOT / "mcp-srg.zip") as srg_zip:
        srg = srg_zip.read("joined.srg").decode().splitlines()

    names = {}
    with zipfile.ZipFile(ROOT / "mcp-names.zip") as names_zip:
        for csv_name in ("fields.csv", "methods.csv"):
            reader = csv.DictReader(io.StringIO(names_zip.read(csv_name).decode()))
            names.update({row["searge"]: row["name"] for row in reader})

    classes, fields, methods = {}, {}, {}
    for line in srg:
        parts = line.split()
        if parts[0] == "CL:":
            classes[parts[1]] = parts[2]
        elif parts[0] == "FD:":
            searge = parts[2].rsplit("/", 1)[1]
            fields[parts[1]] = names.get(searge, searge)
        elif parts[0] == "MD:":
            searge = parts[3].rsplit("/", 1)[1]
            methods[(parts[1], parts[2])] = names.get(searge, searge)

    with zipfile.ZipFile(ROOT / "calamus.jar") as calamus_zip:
        tiny = calamus_zip.read("mappings/mappings.tiny").decode().splitlines()

    inter = {line.split("\t")[1]: line.split("\t")[2] for line in tiny if line.startswith("c\t")}
    out = ["tiny\t2\t0\tintermediary\tnamed"]
    owner = ""
    for line in tiny[1:]:
        parts = line.split("\t")
        if parts[0] == "c":
            owner = parts[1]
            out.append(f"c\t{parts[2]}\t{classes.get(owner, parts[2])}")
        elif len(parts) > 4 and parts[1] in ("f", "m"):
            desc = re.sub(r"L([^;]+);", lambda m: f"L{inter.get(m[1], m[1])};", parts[2])
            if parts[1] == "f":
                name = fields.get(f"{owner}/{parts[3]}", parts[4])
            else:
                name = methods.get((f"{owner}/{parts[3]}", parts[2]), parts[4])
            if parts[3].startswith("<"):
                name = parts[3]
            out.append(f"\t{parts[1]}\t{desc}\t{parts[4]}\t{name}")

    # Calamus shares method identifiers along inheritance chains. Propagate MCP names
    # for matching descriptors so interface/implementation names remain consistent.
    method_names = {}
    for line in out:
        parts = line.split("\t")
        if len(parts) == 5 and parts[1] == "m" and parts[3] != parts[4]:
            method_names[(parts[3], parts[2])] = parts[4]
    for i, line in enumerate(out):
        parts = line.split("\t")
        if len(parts) == 5 and parts[1] == "m":
            parts[4] = method_names.get((parts[3], parts[2]), parts[4])
            out[i] = "\t".join(parts)

    Path("mappings/mcp-1.8.9.tiny").write_text("\n".join(out) + "\n")

    # Record canonical names separately: on-disk replays must survive loader mapping changes.
    packet_types = ["# Canonical Minecraft 1.8.9 play/clientbound names -> Calamus gen2"]
    for line in out:
        parts = line.split("\t")
        if parts[0] == "c" and parts[2].startswith("net/minecraft/network/play/server/"):
            packet_types.append(f"{parts[2].replace('/', '.')}={parts[1].replace('/', '.')}")
    Path("src/ornithe/main/resources/mellow-packet-types.properties").write_text("\n".join(packet_types) + "\n")


if __name__ == "__main__":
    main()
