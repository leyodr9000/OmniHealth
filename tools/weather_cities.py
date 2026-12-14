"""Rebuild offline city lookup from Aliyun DataV administrative areas.

Run from the project root. The app only uses the resulting local index.
"""
import io
import json
from pathlib import Path
import struct
from urllib.request import urlopen


def areas(code):
    url = f"https://geo.datav.aliyun.com/areas_v3/bound/{code}_full.json"
    with urlopen(url, timeout=25) as response:
        return json.load(response)["features"]


def regions():
    for feature in areas(100000):
        props = feature["properties"]
        if not props["name"]:
            continue
        code = props["adcode"]
        if code in {110000, 120000, 310000, 500000, 710000, 810000, 820000}:
            yield feature
        else:
            yield from areas(code)


def build(features):
    output = io.BytesIO()
    for feature in features:
        props = feature["properties"]
        if not props["name"]:
            continue
        geo = feature["geometry"]
        polygons = geo["coordinates"] if geo["type"] == "MultiPolygon" else [geo["coordinates"]]
        for poly in polygons:
            points = [(round(x*10000), round(y*10000)) for x, y in poly[0]]
            if len(points) < 3:
                continue
            x, y = zip(*points)
            output.write(struct.pack(">6i", int(props["adcode"]), min(x), min(y), max(x), max(y), len(points)))
            for point in points:
                output.write(struct.pack(">2i", *point))
    return output.getvalue()


if __name__ == "__main__":
    Path("app/src/main/assets/weather-cities.bin").write_bytes(build(regions()))
