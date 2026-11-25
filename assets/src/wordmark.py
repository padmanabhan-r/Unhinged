# Makes shared/wordmark.json: "Unhinged" in Sofia Sans 800 as one outline per letter, for the opening screen on
# the web (web/index.html) and Android. Run from the repo root, with fonttools and uharfbuzz installed:
#   python3 assets/src/wordmark.py android/app/src/main/res/font/sofia_sans_800.ttf shared/wordmark.json
import json, sys
import uharfbuzz as hb
from fontTools.ttLib import TTFont
from fontTools.pens.svgPathPen import SVGPathPen
from fontTools.pens.transformPen import TransformPen
src, out = sys.argv[1], sys.argv[2]
font = TTFont(src); upm = font['head'].unitsPerEm
blob = hb.Blob.from_file_path(src); face = hb.Face(blob); hbf = hb.Font(face)
buf = hb.Buffer(); buf.add_str('Unhinged'); buf.guess_segment_properties(); hb.shape(hbf, buf, {'kern': True, 'liga': False})
gs = font.getGlyphSet(); order = font.getGlyphOrder()
asc = font['hhea'].ascent; desc = font['hhea'].descent
track = -0.012 * upm
x = 0; letters = []
for info, pos in zip(buf.glyph_infos, buf.glyph_positions):
    name = order[info.codepoint]
    pen = SVGPathPen(gs, ntos=lambda v: ('%.1f' % v).rstrip('0').rstrip('.'))
    # y down, baseline at the ascender line, glyph moved to its own x
    gs[name].draw(TransformPen(pen, (1, 0, 0, -1, x + pos.x_offset, asc - pos.y_offset)))
    letters.append({'char': 'Unhinged'[len(letters)], 'd': pen.getCommands()})
    x += pos.x_advance + track
width = x - track
# tight vertical box: cap height top to descender bottom (the g)
top = asc - font['OS/2'].sCapHeight - 10; bottom = asc - desc
json.dump({'font': 'Sofia Sans 800', 'unitsPerEm': upm, 'viewBox': [0, round(top), round(width), round(bottom - top)], 'letters': letters}, open(out, 'w'), indent=1)
print('width', round(width), 'height', round(bottom - top), 'upm', upm, 'letters', len(letters))
