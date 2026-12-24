"""Generate display-only regional names from the upstream BCData cache."""
import csv
import sys
import json
from pathlib import Path
from xml.sax.saxutils import escape

cache = Path(sys.argv[1])
root = Path(__file__).resolve().parents[1]
arrays = []
versions = json.loads((root / 'tools/game_data_manifest.json').read_text())['regions']
count = max(region['cat_count'] for region in versions.values())
for region, lang in [('en', 'en'), ('tw', 'tw'), ('jp', 'ja'), ('kr', 'ko')]:
    data_version = versions[region].get('data_version', versions[region]['version'])
    names = []
    for index in range(count):
        path = cache / region / data_version / 'resLocal' / f'Unit_Explanation{index + 1}_{lang}.csv'
        forms = []
        if path.is_file():
            with path.open(encoding='utf-8-sig', newline='') as stream:
                forms = [row[0].strip() if row else '' for row in csv.reader(stream, delimiter=',' if region == 'jp' else '|')][:4]
        value = escape(' / '.join(forms)).replace('\\', '\\\\').replace("'", "\\'").replace('"', '\\"')
        names.append('        <item>"' + value + '"</item>')
    arrays.append(f'    <string-array name="cat_names_{region}">\n' + '\n'.join(names) + '\n    </string-array>')
start_marker = '    <!-- BEGIN GENERATED CAT NAMES -->\n'
end_marker = '    <!-- END GENERATED CAT NAMES -->\n'
block = start_marker + '\n'.join(arrays) + '\n' + end_marker
for locale in ['values', 'values-zh-rCN']:
    path = root / 'app/src/main/res' / locale / 'strings.xml'
    source = path.read_text()
    start = source.find(start_marker)
    if start >= 0:
        end = source.index(end_marker, start) + len(end_marker)
        source = source[:start] + block + source[end:]
    else:
        source = source.replace('</resources>', block + '</resources>')
    path.write_text(source)
