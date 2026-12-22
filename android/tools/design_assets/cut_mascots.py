"""디자인 PDF(KoK 앱 UI 리디자인_v3.pdf)의 화면 그림에서 수달·로고를 오려 내 앱 그림(res/drawable-nodpi/kok_*.png)을 만든다.

준비: PDF의 각 쪽에 들어 있는 화면 이미지(1170x2532)를 pdfimg/x<번호>.png로 꺼낸다.
  python -c "import fitz;d=fitz.open('KoK 앱 UI 리디자인_v3.pdf');[fitz.Pixmap(d,i[0]).save(f'pdfimg/x{i[0]}.png') for p in d for i in p.get_images(full=True)]"
  쪽 → 이미지 번호: 2쪽 x9(시작) / 3쪽 x12(홈 기록 없음) / 4쪽 x15(홈 기록 있음) / 5쪽 x18(보호 꺼짐)
                    6쪽 x21(검사 중) / 7쪽 x24(안전) / 8쪽 x27(주의) / 9쪽 x30(위험) / 10쪽 x33(확인 못 함)
                    11쪽 x36(기록) / 12쪽 x39(도움말) / 13쪽 x42(알림 카드)
실행: pdfimg 폴더에서 python cut_mascots.py → out/*.png → android/app/src/main/res/drawable-nodpi/ 로 복사
좌표는 화면 가로 390dp 기준(이미지 픽셀은 3배). 배경은 테두리에서부터 '배경색 같은 픽셀'을 채워 나가며 투명하게 만든다.
keep_rect=True는 배경이 앱 화면 배경과 같아서 네모 그대로 쓰는 그림.
"""
import os
from collections import deque

from PIL import Image, ImageFilter

os.makedirs('out', exist_ok=True)


def sat(c): return max(c) - min(c)
def blue(c): r, g, b = c; return b > r + 60 and b > g + 40 and g < 200
def light(c): r, g, b = c; return (min(c) >= 225 and sat(c) <= 30) or (min(c) >= 170 and b >= r and b >= g and sat(c) <= 70)
def navy(c): r, g, b = c; return max(c) < 95 and b >= r and b >= g - 5 and sat(c) < 70
def red(c): r, g, b = c; return r > 180 and r - g > 115 and r - b > 120
def grey(c): r, g, b = c; return 95 < r < 175 and sat(c) < 40


def cut(src, box, name, pred, split=None, pred2=None, keep_rect=False):
    """box=(x0,y0,x1,y1) dp. split: 이 y(dp) 아래부터는 pred2로 배경 판단(헤더와 본문 색이 다를 때)"""
    im = Image.open(f'x{src}.png').convert('RGB')
    b = tuple(v * 3 for v in box)
    c = im.crop(b)
    if keep_rect:
        c.save(f'out/{name}.png')
        return c
    W, H = c.size
    p = c.load()

    def isbg(x, y):
        col = p[x, y]
        if split is not None and y + b[1] >= split * 3:
            return pred2(col)
        return pred(col)

    bg = [[False] * W for _ in range(H)]
    q = deque()
    for x in range(W):
        for y in (0, H - 1):
            if isbg(x, y) and not bg[y][x]:
                bg[y][x] = True
                q.append((x, y))
    for y in range(H):
        for x in (0, W - 1):
            if isbg(x, y) and not bg[y][x]:
                bg[y][x] = True
                q.append((x, y))
    while q:
        x, y = q.popleft()
        for nx, ny in ((x + 1, y), (x - 1, y), (x, y + 1), (x, y - 1)):
            if 0 <= nx < W and 0 <= ny < H and not bg[ny][nx] and isbg(nx, ny):
                bg[ny][nx] = True
                q.append((nx, ny))
    a = Image.new('L', (W, H), 255)
    ap = a.load()
    for y in range(H):
        for x in range(W):
            if bg[y][x]:
                ap[x, y] = 0
    a = a.filter(ImageFilter.MinFilter(3)).filter(ImageFilter.GaussianBlur(0.8))
    o = c.convert('RGBA')
    o.putalpha(a)
    o = o.crop(o.getbbox())
    o.save(f'out/{name}.png')
    print(name, o.size)
    return o


cut(9, (20, 80, 372, 350), 'kok_onboard', None, keep_rect=True)   # 저장 뒤 왼쪽 위 로고 조각(20~90, 80~97dp)은 흰색으로 칠했다
cut(12, (100, 435, 358, 592), 'kok_empty', None, keep_rect=True)
cut(15, (222, 52, 382, 262), 'kok_home_on', lambda c: blue(c) or light(c))
cut(18, (186, 38, 386, 192), 'kok_home_off', lambda c: navy(c) or light(c))
cut(21, (78, 334, 312, 502), 'kok_checking', None, keep_rect=True)
cut(24, (92, 333, 302, 492), 'kok_safe', None, keep_rect=True)
cut(27, (238, 266, 352, 353), 'kok_caution', grey, split=343, pred2=light)
cut(30, (193, 163, 388, 378), 'kok_danger', red, split=330, pred2=light)
cut(33, (203, 190, 388, 378), 'kok_unknown', navy, split=330, pred2=light)
cut(39, (250, 26, 380, 124), 'kok_help', lambda c: light(c) or navy(c))
cut(15, (33, 672, 88, 727), 'kok_tip_face', None, keep_rect=True)
cut(42, (28, 72, 82, 128), 'kok_toast_face', None, keep_rect=True)
cut(42, (28, 196, 82, 250), 'kok_toast_icon', None, keep_rect=True)
cut(9, (18, 52, 84, 94), 'kok_logo', light)
cut(12, (240, 114, 352, 258), 'kok_card_logo', lambda c: blue(c) and c[0] < 120)
# 앱 아이콘(ic_launcher_kok.png)은 사용자가 보낸 아이콘 그림(1030x1033)에서 바깥 검은 테두리를 파란색(47,91,255)으로 칠하고 512px로 줄였다
