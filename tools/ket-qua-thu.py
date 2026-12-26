#!/usr/bin/env python3
"""In kết quả từng bài thử trên máy ảo ra nhật ký."""
import glob, xml.etree.ElementTree as E
for f in glob.glob("app/build/outputs/androidTest-results/**/*.xml", recursive=True):
    for t in E.parse(f).iter("testcase"):
        x = t.find("failure"); print("KQTH", t.get("name"), "HONG: " + x.text[:700].replace("\n", " | ") if x is not None else "dat")
