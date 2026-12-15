#!/usr/bin/env python3
"""Shows which libraries, plugins and tools in this project have a newer version. It only reports; it never changes
anything.

    python3 tools/updates/check.py          (all)
    python3 tools/updates/check.py --new    (only what is out of date)

Sources:
* gradle/libs.versions.toml (libraries and plugins) and the plugins with a version in build.gradle.kts,
  looked up on Google's Maven, Maven Central and the Gradle plugin portal;
* the Gradle wrapper.

Only final releases count (no alpha, beta, rc). "hold" in tools/updates/hold.json keeps a library on one line, with the
reason; write down there why anything is held back.
Needs Python 3 and the internet. Exit code: 0 all current, 1 something is newer, 2 a lookup failed.
"""
import json
import os
import re
import sys
import urllib.error
import urllib.request
from concurrent.futures import ThreadPoolExecutor

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", ".."))
MAVEN = ("https://dl.google.com/android/maven2", "https://repo1.maven.org/maven2", "https://plugins.gradle.org/m2")
UNSTABLE = re.compile(r"(alpha|beta|rc|cr|dev|eap|snapshot|preview|canary|[.\-]m\d|[.\-]b\d|-pre)", re.I)


def get(url):
    request = urllib.request.Request(url, headers={"User-Agent": "update-check"})
    with urllib.request.urlopen(request, timeout=30) as answer:
        return answer.read().decode("utf-8", "replace")


def read(path):
    with open(os.path.join(ROOT, path), encoding="utf-8") as file:
        return file.read()


def key(version):
    """Sorts versions by their numbers: 1.10.0 after 1.9.2."""
    return [int(n) for n in re.findall(r"\d+", version)]


def flavour(version):
    """The word at the end, e.g. "android" in 33.7.2-android: only versions with the same one are compared."""
    match = re.search(r"-([a-z]+)$", version)
    return match.group(1) if match else ""


def newest(versions, current, line=""):
    fit = [v for v in versions if not UNSTABLE.search(v) and flavour(v) == flavour(current) and v.startswith(line)]
    return max(fit, key=key, default=None)


def maven(group, artifact, current, line=""):
    for base in MAVEN:
        try:
            xml = get(f"{base}/{group.replace('.', '/')}/{artifact}/maven-metadata.xml")
        except urllib.error.HTTPError as error:
            if error.code == 404:
                continue
            raise
        return newest(re.findall(r"<version>([^<]+)</version>", xml), current, line)
    raise LookupError("not on Google's Maven, Maven Central or the plugin portal")


def toml_section(text, name):
    match = re.search(rf"^\[{name}\]\s*$(.*?)(?=^\[|\Z)", text, re.M | re.S)
    return match.group(1) if match else ""


def libraries():
    """(group, artifact, version) of every library and plugin with a version."""
    text = read("gradle/libs.versions.toml")
    versions = dict(re.findall(r'^\s*([\w\-]+)\s*=\s*"([^"]+)"', toml_section(text, "versions"), re.M))
    found = set()
    for row in toml_section(text, "libraries").splitlines():
        ref = re.search(r'version\.ref\s*=\s*"([^"]+)"', row)
        if not ref:
            continue  # versions from the Compose BOM
        module = re.search(r'module\s*=\s*"([^:"]+):([^"]+)"', row)
        group = module.group(1) if module else re.search(r'group\s*=\s*"([^"]+)"', row).group(1)
        artifact = module.group(2) if module else re.search(r'name\s*=\s*"([^"]+)"', row).group(1)
        found.add((group, artifact, versions[ref.group(1)]))
    for row in toml_section(text, "plugins").splitlines():
        plugin = re.search(r'id\s*=\s*"([^"]+)".*version\.ref\s*=\s*"([^"]+)"', row)
        if plugin:
            found.add((plugin.group(1), plugin.group(1) + ".gradle.plugin", versions[plugin.group(2)]))
    for path in ("build.gradle.kts", "app/build.gradle.kts"):
        for plugin, version in re.findall(r'id\("([\w.\-]+)"\)\s+version\s+"([^"]+)"', read(path)):
            found.add((plugin, plugin + ".gradle.plugin", version))
    return sorted(found)


def check_library(library, hold):
    group, artifact, version = library
    name = group if artifact.endswith(".gradle.plugin") else f"{group}:{artifact}"
    rule = hold.get(name, {})
    return name, version, maven(group, artifact, version, rule.get("line", "")), rule.get("why", "")


def check_gradle():
    ours = re.search(r"gradle-([\d.]+)-", read("gradle/wrapper/gradle-wrapper.properties")).group(1)
    return "Gradle wrapper", ours, json.loads(get("https://services.gradle.org/versions/current"))["version"], ""


def main():
    only_new = "--new" in sys.argv[1:]
    hold = json.loads(read("tools/updates/hold.json"))["hold"]
    jobs = [(lambda lib=lib: check_library(lib, hold), lib[0] + ":" + lib[1]) for lib in libraries()]
    jobs.append((check_gradle, "Gradle wrapper"))

    def run(job):
        try:
            return job[0](), None
        except Exception as error:  # one failed lookup must not hide the others
            return (job[1], "?", None, ""), f"{type(error).__name__}: {error}"

    with ThreadPoolExecutor(8) as pool:
        results = list(pool.map(run, jobs))
    newer = failed = 0
    for (name, ours, latest, note), error in results:
        if error or latest is None:
            state, failed = f"lookup failed ({error or 'no release found'})", failed + 1
        elif key(latest) > key(ours):
            state, newer = f"NEW: {latest}", newer + 1
        else:
            state = "current"
        if only_new and state == "current":
            continue
        print(f"  {name:58} {ours:14} {state}" + (f"  ({note})" if note else ""))
    print(f"\n{newer} newer, {failed} problems, {len(results)} checked")
    sys.exit(2 if failed else 1 if newer else 0)


if __name__ == "__main__":
    main()
