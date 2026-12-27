#!/usr/bin/env python3
"""Find one node in a uiautomator dump and print its centre as "x y".

Used by signin.sh to drive Google's web sign-in inside Spool's WebView. Prints
nothing when the node is not on the page, so the caller can decide what that
means instead of tapping a guess.
"""
import re
import sys

xml_path, kind = sys.argv[1], sys.argv[2]
xml = open(xml_path, encoding="utf-8", errors="replace").read()

nodes = []
for m in re.finditer(r"<node[^>]*>", xml):
    tag = m.group(0)

    def attr(name):
        hit = re.search(name + r'="([^"]*)"', tag)
        return hit.group(1) if hit else ""

    bounds = re.search(r'bounds="\[(-?\d+),(-?\d+)\]\[(-?\d+),(-?\d+)\]"', tag)
    if not bounds:
        continue
    x1, y1, x2, y2 = map(int, bounds.groups())
    if x2 <= x1 or y2 <= y1:
        continue
    nodes.append(
        {
            "cls": attr("class"),
            "text": attr("text"),
            "desc": attr("content-desc"),
            "rid": attr("resource-id"),
            "pwd": attr("password") == "true",
            "clickable": attr("clickable") == "true",
            "xy": ((x1 + x2) // 2, (y1 + y2) // 2),
            "y": y1,
        }
    )


def hay(node):
    return (node["text"] + " " + node["desc"]).strip().lower()


if kind == "signin":
    for n in nodes:
        if "sign in with google" in hay(n):
            print(*n["xy"])
            break
elif kind == "email":
    for n in nodes:
        if "EditText" in n["cls"] or "identifier" in n["rid"]:
            print(*n["xy"])
            break
elif kind == "password":
    for n in nodes:
        if n["pwd"] or "password" in n["rid"]:
            print(*n["xy"])
            break
elif kind == "next":
    wanted = ["next", "continue", "sign in", "log in", "allow", "i agree"]
    for word in wanted:
        for n in sorted(nodes, key=lambda d: d["y"]):
            if n["clickable"] and hay(n) == word:
                print(*n["xy"])
                sys.exit(0)
    for word in wanted:
        for n in sorted(nodes, key=lambda d: d["y"]):
            if n["clickable"] and word in hay(n):
                print(*n["xy"])
                sys.exit(0)
elif kind == "text":
    # Print every visible string, one per line, for the challenge scan.
    for n in nodes:
        for value in (n["text"], n["desc"]):
            if value.strip():
                print(value.strip())
