"""Reject an iOS build that has no dated release notes for its version/build."""
import argparse
import datetime
import json
import re
from pathlib import Path

parser = argparse.ArgumentParser()
parser.add_argument('--version', required=True)
parser.add_argument('--build', type=int, required=True)
parser.add_argument('--stamp')
args = parser.parse_args()
root = Path(__file__).resolve().parents[2]

def read(platform, package):
    source = json.loads((root / 'releases' / (platform + '.json')).read_text())
    assert source['packageName'] == package
    rows = source['history']
    assert rows, 'Release history is empty'
    previous = float('inf')
    names = set()
    for row in rows:
        code = row['versionCode']
        assert type(code) is int and 0 < code < previous, 'Build numbers must be unique and descending'
        previous = code
        name = row['versionName']
        assert re.fullmatch(r'\d+\.\d+\.\d+', name) and name not in names
        names.add(name)
        assert datetime.date.fromisoformat(row['date']).isoformat() == row['date']
        assert 1 <= len(row['notes']) <= 30
        assert all(isinstance(n, str) and n.strip() and len(n) <= 1000 for n in row['notes'])
    return rows

android = read('android', 'cn.goodsilk.zzdoa')
ios = read('ios', 'cn.goodsilk.zzdoa.ios')
assert ios[0]['versionCode'] == args.build and ios[0]['versionName'] == args.version, \
    'Add a dated iOS release history entry before building a new version'
if args.stamp:
    target = Path(args.stamp)
    target.parent.mkdir(parents=True, exist_ok=True)
    target.write_text(f'{args.version}/{args.build}\n')
print(f'Release history validated: APK {len(android)} records, iOS {len(ios)} records; update {len(android)+len(ios)-1}.')
