"""List failing unit tests with their message and first app stack line.
usage: python tools/failed_tests.py"""
import glob, html, os, re
root = os.path.join(os.path.dirname(__file__), "..", "app", "build", "test-results", "testDebugUnitTest")
found = False
for f in glob.glob(os.path.join(root, "*.xml")):
    x = open(f, encoding="utf-8").read()
    for m in re.finditer(r'<testcase name="([^"]*)"[^>]*>\s*<failure message="([^"]{0,400})[^>]*>([^<]{0,2000})', x):
        found = True
        where = [l.strip() for l in m.group(3).splitlines() if "solarfaultdetective" in l][:1]
        print(f"{os.path.basename(f).split('.')[-2]}.{m.group(1)}: {html.unescape(m.group(2))} {where}")
print("" if found else "No failing tests.")
