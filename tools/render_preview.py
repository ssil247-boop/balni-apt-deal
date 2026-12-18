#!/usr/bin/env python3
"""
Balni 부동산 급매 v1.9 — 예상화면 미리보기 렌더러.

안경 HUD 는 실제 앱이 쓰는 `HudLayoutEngine` 좌표(JSON 으로 내보낸 것)를 그대로 그린다.
  · downloads/balni-apt-deal/hud_480_summary.json
  · downloads/balni-apt-deal/hud_480_detail.json
폰 화면은 activity_main.xml / item_deal_card.xml 의 배치·색·문구를 그대로 흉내 낸다.

사용법: python3 tools/render_preview.py
결과:  downloads/balni-apt-deal/preview_phone_v1_9.png
       downloads/balni-apt-deal/preview_phone_v1_4_manual.png
       downloads/balni-apt-deal/preview_glasses_hud_v1.png
"""
import json
import os
from PIL import Image, ImageDraw, ImageFont

BASE = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
OUT = "/workspace/downloads/balni-apt-deal"
SANS = "/usr/share/fonts/pickle-hwp/NotoSansCJKkr-Regular.ttf"
MONO = "/usr/share/fonts/pickle-hwp/NotoSansMonoCJKkr-Regular.ttf"

# 앱 리소스와 같은 색
BG = "#F7F8FA"
SURFACE = "#FFFFFF"
PRIMARY = "#0B7A3B"
PRIMARY_DARK = "#075C2C"
STOP = "#C62828"
TEXT = "#1B1D21"
DIM = "#6B7280"
DIVIDER = "#E5E7EB"
CHIP_BG = "#F1F3F5"
TAG_LOW = "#E7F6EE"
HUD = {"BRIGHT": "#00FF66", "NORMAL": "#00CC52", "DIM": "#007A33"}


def font(path, size):
    return ImageFont.truetype(path, size)


def rounded(draw, xy, radius, fill=None, outline=None, width=1):
    draw.rounded_rectangle(xy, radius=radius, fill=fill, outline=outline, width=width)


def wrap_draw(draw, text, fnt, max_w):
    words = text.split(" ")
    lines, cur = [], ""
    for w in words:
        cand = (cur + " " + w).strip()
        if draw.textlength(cand, font=fnt) <= max_w or not cur:
            cur = cand
        else:
            lines.append(cur)
            cur = w
    if cur:
        lines.append(cur)
    return lines


# ─────────────────────────────── 안경 HUD ───────────────────────────────

def render_hud(frame_path, scale=2):
    with open(frame_path, encoding="utf-8") as f:
        frame = json.load(f)
    w, h = frame["width"] * scale, frame["height"] * scale
    img = Image.new("RGB", (w, h), "#000000")
    d = ImageDraw.Draw(img)
    for r in frame.get("rules", []):
        d.line([r["x1"] * scale, r["y1"] * scale, r["x2"] * scale, r["y2"] * scale],
               fill=HUD[r["shade"]], width=max(1, int(scale * 0.7)))
    for b in frame.get("boxes", []):
        rounded(d, [b["x"] * scale, b["y"] * scale,
                    (b["x"] + b["w"]) * scale, (b["y"] + b["h"]) * scale],
                radius=int(8 * scale), outline=HUD[b["shade"]], width=max(1, int(scale * 0.8)))
    for t in frame["texts"]:
        size = max(8, int(round(t["size"] * scale)))
        fnt = font(MONO, size)
        x, y = t["x"] * scale, t["baseline"] * scale
        anchor = {"LEFT": "ls", "CENTER": "ms", "RIGHT": "rs"}[t["align"]]
        kw = {}
        if t["bold"]:
            kw["stroke_width"] = max(1, int(scale * 0.5))
            kw["stroke_fill"] = HUD[t["shade"]]
        d.text((x, y), t["text"], font=fnt, fill=HUD[t["shade"]], anchor=anchor, **kw)
    return img


def build_glasses_preview():
    summary = render_hud(os.path.join(OUT, "hud_480_summary.json"))
    detail = render_hud(os.path.join(OUT, "hud_480_detail.json"))
    drop = render_hud(os.path.join(OUT, "hud_480_drop.json"))
    pad, caption_h, gap = 40, 92, 36
    panels = [summary, detail, drop]
    W = pad * 2 + sum(p.width for p in panels) + gap * (len(panels) - 1)
    top_h = max(p.height for p in panels)
    H = pad + caption_h + top_h + pad + 46
    img = Image.new("RGB", (W, H), "#101214")
    d = ImageDraw.Draw(img)
    cap = font(SANS, 26)
    sub = font(SANS, 19)
    dim = "#9AA3AE"
    d.text((pad, 22), "Rokid AI Glasses HUD · 480×480 · 480×640 (실제 렌더 배율 ×2)", font=cap, fill="#FFFFFF")
    d.text((pad, 56), "왼쪽: 급매 알림(호가 비교)  ·  가운데: 길게 눌러 상세  ·  오른쪽: 실거래 급락(검색 키 없이, 480×640)",
           font=sub, fill=dim)
    top = pad + caption_h
    x = pad
    for panel in panels:
        img.paste(panel, (x, top))
        d.rectangle([x - 2, top - 2, x + panel.width + 1, top + panel.height + 1], outline="#2A2F35")
        x += panel.width + gap
    d.text((pad, top + top_h + 14),
           "제목 아래 '위치 시·구·동' 줄 · 상태줄 y=60 (안경 OS 상단 바 회피) · 색 #00FF66 단색 · 검정 바탕 · TTS 동시 안내 (v1.8: 낙폭 25% 이상 이상치 제외 · 같은 이름이라도 동이 다르면 다른 단지)",
           font=sub, fill=dim)
    out = os.path.join(OUT, "preview_glasses_hud_v1.png")
    img.save(out)
    return out


# ─────────────────────────────── 폰 화면 ───────────────────────────────

def chip(d, x, y, w, h, label, on, fnt):
    if on:
        rounded(d, [x, y, x + w, y + h], radius=h // 2, fill=PRIMARY)
        color = "#FFFFFF"
    else:
        rounded(d, [x, y, x + w, y + h], radius=h // 2, fill=CHIP_BG, outline=DIVIDER)
        color = TEXT
    tw = d.textlength(label, font=fnt)
    d.text((x + (w - tw) / 2, y + (h - fnt.size) / 2 - 2), label, font=fnt, fill=color)


def chip_row(d, x, y, w, labels, on_index, h=84, gap=12):
    fnt = font(SANS, 30)
    n = len(labels)
    cw = (w - gap * (n - 1)) / n
    for i, label in enumerate(labels):
        chip(d, x + i * (cw + gap), y, cw, h, label, i == on_index, fnt)
    return y + h


def switch_row(d, x, y, w, label, on, size=28):
    """안드로이드 Switch 흉내 — 왼쪽 라벨, 오른쪽 토글"""
    fnt = font(SANS, size)
    d.text((x, y), label, font=fnt, fill=TEXT)
    tw, th = 96, 48
    sx = x + w - tw
    rounded(d, [sx, y - 6, sx + tw, y - 6 + th], radius=th // 2,
            fill=PRIMARY if on else CHIP_BG, outline=None if on else DIVIDER)
    cx_ = sx + (tw - 22 if on else 26)
    d.ellipse([cx_ - 18, y + 4, cx_ + 18, y + 40], fill="#FFFFFF")
    return y + th


def build_phone_preview(version="1.9", version_code=10, out_name="preview_phone_v1_9.png", v110=False, v112=False, v113=False, v114=False, v115=False):
    # v1.14·v1.15 미리보기는 v1.13 카드 내용을 그대로 쓰고, 아래에 해당 버전 안내 카드를 추가한다
    v113_card = v113 or v114 or v115
    W, H = 1080, (8000 if v115 else 6600)
    img = Image.new("RGB", (W, H), BG)
    d = ImageDraw.Draw(img)
    f_title = font(SANS, 52)
    f_sub = font(SANS, 28)
    f_card_title = font(SANS, 36)
    f_label = font(SANS, 26)
    f_body = font(SANS, 30)
    f_small = font(SANS, 26)
    f_input = font(SANS, 30)
    f_btn = font(SANS, 38)
    f_price = font(SANS, 46)

    # 상태 바
    d.rectangle([0, 0, W, 64], fill=SURFACE)
    d.text((36, 18), "9:41", font=font(SANS, 28), fill=TEXT)
    d.text((W - 180, 18), "Wi-Fi  5G  ▮", font=font(SANS, 26), fill=TEXT)

    pad = 36
    y = 96
    d.text((pad, y), "Balni 부동산 급매", font=f_title, fill=TEXT)
    y += 62
    d.text((pad, y), "실거래가 대비 급매 감시 · 로키드 안경 HUD 알림", font=f_sub, fill=DIM)
    y += 62

    def card(y, height):
        rounded(d, [pad, y, W - pad, y + height], radius=28, fill=SURFACE, outline=DIVIDER)
        return y

    # 1) 안경 연결 / 매물 찾기 / 음성 제어 카드 (v1.2)
    ch = 500
    card(y, ch)
    cx = pad + 32
    cy = y + 30
    d.ellipse([cx, cy + 6, cx + 20, cy + 26], fill=PRIMARY)
    d.text((cx + 34, cy), "안경 연결됨 (1대) · 매물 찾는 중 · 1일 간격", font=f_body, fill=TEXT)
    # 두 상태 모두 켜져 있으므로 두 버튼 다 빨간 '연결 중지' / '매물 찾기 종료'
    by = cy + 60
    btn_w = (W - pad - 32 - cx - 16) / 2
    f_btn2 = font(SANS, 34)
    for i, lab in enumerate(["연결 중지", "매물 찾기 종료"]):
        bx = cx + i * (btn_w + 16)
        rounded(d, [bx, by, bx + btn_w, by + 108], radius=24, fill=STOP)
        tw = d.textlength(lab, font=f_btn2)
        d.text((bx + (btn_w - tw) / 2, by + 30), lab, font=f_btn2, fill="#FFFFFF")
    d.text((cx, by + 126), "마지막 스캔: 12-17 11:32 · 실거래 급락 1건 · 단지 6곳 확인 · 직거래 1건·이상치 1건 제외",
           font=f_small, fill=DIM)
    cy = by + 176
    d.line([cx, cy, W - pad - 32, cy], fill=DIVIDER, width=2)
    cy += 26
    switch_row(d, cx, cy, W - pad - 32 - cx, "안경 음성 제어", True)
    cy += 62
    for line in wrap_draw(
            d,
            "켜면 안경 한 번 탭이 음성 명령이 됩니다 · 말로: 다음 · 상세 · 요약 · 스캔 · 종료 · 업데이트",
            font(SANS, 23), W - pad - 32 - cx):
        d.text((cx, cy), line, font=font(SANS, 23), fill=DIM)
        cy += 32
    cy += 6
    rounded(d, [cx, cy, W - pad - 32, cy + 84], radius=22, fill=SURFACE, outline=PRIMARY, width=2)
    lab = "음성 명령"
    tw = d.textlength(lab, font=font(SANS, 32))
    center = (cx + W - pad - 32) / 2
    mx = center - (tw + 42) / 2
    # 마이크 아이콘 (이모지 대신 직접 그린다 — 미리보기 폰트에 이모지가 없음)
    rounded(d, [mx, cy + 22, mx + 16, cy + 48], radius=8, fill=PRIMARY)
    d.line([mx + 8, cy + 48, mx + 8, cy + 58], fill=PRIMARY, width=3)
    d.line([mx - 2, cy + 58, mx + 18, cy + 58], fill=PRIMARY, width=3)
    d.text((mx + 30, cy + 22), lab, font=font(SANS, 32), fill=PRIMARY)
    y += ch + 26

    # 2) 조건 설정 카드
    ch = 1250
    card(y, ch)
    cy = y + 30
    d.text((cx, cy), "조건 설정", font=f_card_title, fill=TEXT)
    cy += 62
    d.text((cx, cy), "실거래가 비교 기간", font=f_label, fill=DIM)
    cy += 40
    cy = chip_row(d, cx, cy, W - 2 * (pad + 32), ["6개월", "9개월", "1년"], 2) + 18
    d.text((cx, cy), "2026.01 ~ 2026.12 (1년) 실거래가와 비교", font=f_small, fill=DIM)
    cy += 52
    d.text((cx, cy), "지역 (중복 선택)", font=f_label, fill=DIM)
    cy += 40
    fnt = font(SANS, 30)
    labels = ["서울", "인천", "경기"]
    on = [True, True, False]
    cw = (W - 2 * (pad + 32) - 24) / 3
    for i, lab in enumerate(labels):
        chip(d, cx + i * (cw + 12), cy, cw, 84, lab, on[i], fnt)
    cy += 104
    d.text((cx, cy), "인천 서해구(옛 서구)·검단구·연수구 외 22곳 (총 25곳)", font=f_small, fill=DIM)
    cy += 44
    rounded(d, [cx, cy, W - pad - 32, cy + 84], radius=22, fill=SURFACE, outline=PRIMARY, width=2)
    d.text((cx + 190, cy + 20), "구·시 자세히 선택", font=font(SANS, 30), fill=PRIMARY)
    cy += 112
    d.text((cx, cy), "평형 / 면적", font=f_label, fill=DIM)
    cy += 40
    cy = chip_row(d, cx, cy, W - 2 * (pad + 32), ["전체", "20평대", "30평대", "40평+"], 2) + 18
    d.text((cx, cy), "급매 기준 (기준가 대비)", font=f_label, fill=DIM)
    cy += 40
    cy = chip_row(d, cx, cy, W - 2 * (pad + 32), ["3%", "5%", "7%", "10%"], 1) + 18
    d.text((cx, cy), "전용면적→공급면적 환산 평형(전용/0.74) 기준 · 84.97㎡ = 35평형", font=f_small, fill=DIM)
    cy += 42
    for line in wrap_draw(
            d,
            "기준가 대비 25% 이상 낮은 거래·호가는 이상치(전세·오타·다른 단지)로 보고 제외합니다 · 실제 급매 3~24%만 알립니다",
            font(SANS, 23), W - 2 * (pad + 32)):
        d.text((cx, cy), line, font=font(SANS, 23), fill=DIM)
        cy += 32
    cy += 12
    d.text((cx, cy), "자동 스캔 간격 (일 단위)", font=f_label, fill=DIM)
    cy += 40
    cy = chip_row(d, cx, cy, W - 2 * (pad + 32), ["하루", "일주일", "수동입력", "끄기"], 0) + 20
    d.text((cx, cy), "현재 1일 간격 (24시간)", font=f_small, fill=DIM)
    y += ch + 26

    # 3) API 키 카드 (v1.9 — 급매물은 블로그·웹 호가에서만)
    ch = 1010
    card(y, ch)
    cy = y + 30
    d.text((cx, cy), "공식 API 키 (이 휴대폰에만 저장)", font=f_card_title, fill=TEXT)
    cy += 46
    for line in wrap_draw(
            d,
            "급매물은 블로그·웹 게시글의 호가로만 찾습니다. 네이버·카카오 검색 키가 없으면 급매 후보를 만들지 않고 안내만 합니다. (data.go.kr 키는 실거래가 조회용)",
            font(SANS, 24), W - pad - 32 - cx):
        d.text((cx, cy), line, font=font(SANS, 24), fill=DIM)
        cy += 32
    cy += 22
    for label, value in (
        ("data.go.kr 서비스키 (Decoding) — 필수", "••••••••••••••••••••••••"),
        ("네이버 Client ID (선택)", "••••••••••••••"),
        ("네이버 Client Secret (선택)", "••••••••••••••••"),
        ("카카오 REST API 키 (급매물 검색에 필요 · 무료)", "••••••••••••••••••••"),
    ):
        d.text((cx, cy), label, font=f_label, fill=DIM)
        cy += 34
        rounded(d, [cx, cy, W - pad - 32, cy + 76], radius=18, fill="#F9FAFB", outline=DIVIDER)
        d.text((cx + 20, cy + 20), value, font=f_input, fill=TEXT)
        cy += 92

    # v1.9 — 키 상태줄 + 카카오 키 안내 배너 + 급락 옵션(기본 꺼짐)
    d.text((cx, cy), "실거래가 키 저장됨 · 네이버 없음 · 카카오 없음 → 급매물 검색 키 없음 — 카카오 REST API 키(무료) 필요",
           font=font(SANS, 22), fill=DIM)
    cy += 44
    banner = ("블로그·웹 급매물 검색을 위해 카카오 REST API 키(무료)를 입력해 주세요 — "
              "낮은 실거래가(이미 팔린 거래)는 급매물로 보여 주지 않습니다.")
    lines = wrap_draw(d, banner, font(SANS, 23), W - pad - 32 - cx - 28)
    bh = 24 + len(lines) * 32
    rounded(d, [cx, cy, W - pad - 32, cy + bh], radius=16, fill=TAG_LOW)
    ly = cy + 12
    for line in lines:
        d.text((cx + 14, ly), line, font=font(SANS, 23), fill=PRIMARY_DARK)
        ly += 32
    cy += bh + 22
    switch_row(d, cx, cy, W - pad - 32 - cx, "실거래 급락도 함께 보기 (고급 · 기본 꺼짐)", False, size=26)
    cy += 58
    for line in wrap_draw(
            d,
            "켜면 급매물 뒤에 「최근 3개월 최저 실거래 vs 직전 평균」 카드가 함께 올라옵니다. 매물이 아니라 지난 거래이므로 기본은 꺼져 있습니다.",
            font(SANS, 22), W - pad - 32 - cx):
        d.text((cx, cy), line, font=font(SANS, 22), fill=DIM)
        cy += 30
    y += ch + 26

    # 4) 매물 직접 비교 카드
    ch = 420
    card(y, ch)
    cy = y + 30
    d.text((cx, cy), "매물 직접 비교", font=f_card_title, fill=TEXT)
    cy += 52
    rounded(d, [cx, cy, W - pad - 32, cy + 76], radius=18, fill="#F9FAFB", outline=DIVIDER)
    d.text((cx + 20, cy + 20), "송도더샵센트럴파크", font=f_input, fill=TEXT)
    cy += 92
    half = (W - 2 * (pad + 32) - 16) / 2
    rounded(d, [cx, cy, cx + half * 0.82, cy + 76], radius=18, fill="#F9FAFB", outline=DIVIDER)
    d.text((cx + 20, cy + 20), "84.97", font=f_input, fill=TEXT)
    rounded(d, [cx + half * 0.82 + 16, cy, W - pad - 32, cy + 76], radius=18, fill="#F9FAFB", outline=DIVIDER)
    d.text((cx + half * 0.82 + 36, cy + 20), "79500", font=f_input, fill=TEXT)
    cy += 92
    rounded(d, [cx, cy, W - pad - 32, cy + 80], radius=22, fill=PRIMARY)
    lab = "실거래가와 비교"
    tw = d.textlength(lab, font=font(SANS, 32))
    d.text(((cx + W - pad - 32) / 2 - tw / 2, cy + 20), lab, font=font(SANS, 32), fill="#FFFFFF")
    y += ch + 26

    # 5) 테스트/스캔 버튼
    rounded(d, [pad, y, W - pad, y + 96], radius=24, fill=SURFACE, outline=PRIMARY, width=2)
    lab = "테스트용 가상 급매 알림 보내기"
    tw = d.textlength(lab, font=font(SANS, 32))
    d.text(((W) / 2 - tw / 2, y + 26), lab, font=font(SANS, 32), fill=PRIMARY)
    y += 112
    rounded(d, [pad, y, W - pad, y + 88], radius=24, fill=SURFACE, outline=PRIMARY, width=2)
    lab = "지금 한 번 스캔"
    tw = d.textlength(lab, font=font(SANS, 32))
    d.text(((W) / 2 - tw / 2, y + 22), lab, font=font(SANS, 32), fill=PRIMARY)
    y += 112

    # 6) 급매 후보 카드 (호가 비교 + v1.3 실거래 급락, v1.5 위치 배지)
    ch = 1270
    card(y, ch)
    cy = y + 30
    d.text((cx, cy), "급매 후보", font=f_card_title, fill=TEXT)
    cy += 58
    inner_x2 = W - pad - 32
    rounded(d, [cx, cy, inner_x2, cy + 520], radius=20, fill="#F9FAFB", outline=DIVIDER)
    ix = cx + 26
    iy = cy + 24
    # v1.5 — 카드 맨 윗줄 시·구·동 배지 (item_deal_card.xml 의 cardLocation)
    # v1.13 — 실제 사례: 검단 호반써밋1차 34A 정남향 인기동 7.2억 급매 (당근부동산·직거래 표기)
    loc = "인천 검단구 당하동" if v113_card else "인천 연수구 송도동"
    lw = d.textlength(loc, font=font(SANS, 26)) + 32
    rounded(d, [ix, iy - 4, ix + lw, iy + 44], radius=12, fill="#EFF3F6", outline="#D8DEE6")
    d.text((ix + 16, iy + 4), loc, font=font(SANS, 26), fill=PRIMARY_DARK)
    iy += 56
    d.text((ix, iy), "호반써밋1차" if v113_card else "송도더샵센트럴파크", font=font(SANS, 34), fill=TEXT)
    badge = "16.3% 낮음" if v113_card else "6.5% 낮음"
    bw = d.textlength(badge, font=font(SANS, 26)) + 32
    rounded(d, [inner_x2 - 26 - bw, iy - 4, inner_x2 - 26, iy + 44], radius=12, fill=TAG_LOW)
    d.text((inner_x2 - 26 - bw + 16, iy + 4), badge, font=font(SANS, 26), fill=PRIMARY)
    iy += 52
    d.text((ix, iy), "35평형 · 84.97㎡ · 34A 타입(30평대)" if v113_card else "35평형 · 84.97㎡ · 35평형(30평대)", font=font(SANS, 26), fill=DIM)
    iy += 46
    d.text((ix, iy), "매물 7억 2,000만원" if v113_card else "매물 7억 9,500만원", font=f_price, fill=TEXT)
    iy += 62
    compare_text = (
        "2026.12.05 실거래 8억 6,000만원 대비 1억 4,000만원(16.3%) 낮음"
        if v113_card else "2026.11.18 실거래 8억 5,000만원 대비 5,500만원(6.5%) 낮음"
    )
    d.text((ix, iy), compare_text, font=font(SANS, 26), fill=PRIMARY)
    iy += 46
    review_text = "실거주 후기: 지하철역까지 도보 5분, 단지 안이 조용하고 주차 공간이 넉넉합니다."
    for line in wrap_draw(d, review_text, font(SANS, 26), inner_x2 - ix - 26):
        d.text((ix, iy), line, font=font(SANS, 26), fill=DIM)
        iy += 36
    iy += 6
    trades_text = (
        "최근 실거래: 2026.12.05 8억 6,000만원 · 2026.11.12 8억 6,000만원"
        if v113_card else "최근 실거래: 2026.11.18 8억 5,000만원 · 2026.10.02 8억 4,200만원"
    )
    d.text((ix, iy), trades_text, font=font(SANS, 23), fill=DIM)
    iy += 44
    bw2 = (inner_x2 - ix - 24) / 3
    for i, lab in enumerate(["네이버부동산", "호갱노노", "평면도·후기"]):
        bx = ix + i * (bw2 + 12)
        rounded(d, [bx, iy, bx + bw2, iy + 68], radius=18, fill=SURFACE, outline=PRIMARY, width=2)
        tw = d.textlength(lab, font=font(SANS, 24))
        d.text((bx + (bw2 - tw) / 2, iy + 20), lab, font=font(SANS, 24), fill=PRIMARY)
    iy += 84
    rounded(d, [ix, iy, inner_x2 - 26, iy + 68], radius=18, fill=PRIMARY)
    lab = "이 후보를 안경으로 보내기"
    tw = d.textlength(lab, font=font(SANS, 24))
    d.text(((ix + inner_x2 - 26) / 2 - tw / 2, iy + 20), lab, font=font(SANS, 24), fill="#FFFFFF")
    iy += 80
    # v1.10 — 바로가기 검색어 자리에 출처 줄 + [출처 글] 버튼을 그린다
    if v110 or v112 or v113 or v114:
        if v113_card:
            src = "당근부동산 · 출처 글 2026.12.16 작성"
        elif v112:
            src = "청라대박부동산 작성 · 출처 글 2026.12.10 작성"
        else:
            src = "출처 글 2026.12.10 작성"
        f_src = font(SANS, 22)
        d.text((ix, iy + 12), src, font=f_src, fill=DIM)
        lab_src = "[출처 글]"
        sw = d.textlength(lab_src, font=f_src) + 30
        sx = max(ix + d.textlength(src, font=f_src) + 18, inner_x2 - 26 - sw)
        rounded(d, [sx, iy, sx + sw, iy + 46], radius=16, fill=SURFACE, outline=PRIMARY, width=2)
        d.text((sx + 15, iy + 11), lab_src, font=f_src, fill=PRIMARY)
        iy += 54
    else:
        # v1.6 — 바로가기 검색어에 시·구·동이 들어간다 ("위치가 떠야 매물검색이 되지")
        for line in wrap_draw(
                d,
                "바로가기 검색어: 인천 연수구 송도동 송도더샵센트럴파크 (지역 + 단지명)",
                font(SANS, 23), inner_x2 - ix - 26):
            d.text((ix, iy), line, font=font(SANS, 23), fill=DIM)
            iy += 32

    # v1.9 — 검색 키가 없을 때의 화면: 낮은 실거래가를 급매물로 보여 주지 않는다
    cy += 600
    rounded(d, [cx, cy, inner_x2, cy + 320], radius=20, fill="#F9FAFB", outline=DIVIDER)
    iy = cy + 28
    for line in wrap_draw(
            d,
            "블로그·웹 급매물 검색을 위해 카카오 REST API 키(무료)를 입력해 주세요",
            font(SANS, 30), inner_x2 - ix - 26):
        d.text((ix, iy), line, font=font(SANS, 30), fill=TEXT)
        iy += 42
    iy += 10
    for line in wrap_draw(
            d,
            "단지 6곳 실거래가 확인 · 낮은 실거래가(이미 팔린 거래)는 급매물로 보여 주지 않습니다.",
            font(SANS, 23), inner_x2 - ix - 26):
        d.text((ix, iy), line, font=font(SANS, 23), fill=DIM)
        iy += 32
    iy += 12
    for line in wrap_draw(
            d,
            "카카오 키는 developers.kakao.com 에서 무료로 발급받아 「API 키」 칸에 넣으면 됩니다.",
            font(SANS, 23), inner_x2 - ix - 26):
        d.text((ix, iy), line, font=font(SANS, 23), fill=PRIMARY)
        iy += 32
    y += ch + 26

    if v115:
        # 6-2) v1.15 — 시간 경과 후 꺼짐(비정상종료) 수정: dataSync 6시간 한도 → connectedDevice + WorkManager
        ch = 1330
        card(y, ch)
        cy = y + 30
        d.text((cx, cy), "v1.15 시간 경과 후 꺼짐(비정상종료) 수정", font=f_card_title, fill=TEXT)
        cy += 54
        for line in wrap_draw(
                d,
                "「앱실행 시간경과후 꺼져」 — Android 15+ 의 dataSync 포그라운드 서비스는 24시간 중 6시간만 허용됩니다. "
                "주기 스캔 티커가 하루 종일 dataSync 전경을 붙잡아 한도를 다 쓰면 시스템이 서비스를 강제 종료(크래시)했습니다.",
                font(SANS, 25), inner_x2 - cx):
            d.text((cx, cy), line, font=font(SANS, 25), fill=DIM)
            cy += 34
        cy += 16
        rows = (
            ("안경 연결 타입", "connectedDevice — 블루투스 SPP 연결은 시간 제한 없음 (dataSync 6시간 한도와 분리)", "수정"),
            ("dataSync 잔여 점유", "실제 스캔·업데이트 중에만 잠깐 — 매물 찾기 대기 중에는 포그라운드를 잡지 않음", "수정"),
            ("onTimeout 안전 정리", "Android 15+ 6시간 한도 도달 시 크래시 없이 stopForeground·stopSelf + 다음 스캔 재예약", "추가"),
            ("주기 스캔 WorkManager", "하루·일주일 간격 스캔을 WorkManager 예약 체인으로 — 프로세스가 죽어도 유지", "변경"),
            ("포그라운드 시작 방어", "ForegroundServiceStartNotAllowedException·SecurityException 등에도 안전 종료 · START_NOT_STICKY", "추가"),
            ("BLUETOOTH_CONNECT", "권한 있을 때만 connectedDevice 타입 + ServiceCompat.startForeground, 없으면 안내", "검증"),
            ("크래시 기록", "예상치 못한 예외 요약을 Prefs 에 저장 — 다음 실행 때 원인 요약을 보여 줌", "추가"),
        )
        for title, why, verdict in rows:
            rounded(d, [cx, cy, inner_x2, cy + 112], radius=18, fill="#F9FAFB", outline=DIVIDER)
            color = STOP if verdict == "제외" else PRIMARY
            d.text((cx + 20, cy + 16), title, font=font(SANS, 28), fill=TEXT)
            tw = d.textlength(verdict, font=font(SANS, 24)) + 30
            rounded(d, [inner_x2 - 18 - tw, cy + 14, inner_x2 - 18, cy + 52], radius=12,
                    fill="#FDECEC" if verdict == "제외" else TAG_LOW)
            d.text((inner_x2 - 18 - tw + 15, cy + 18), verdict, font=font(SANS, 24), fill=color)
            for line in wrap_draw(d, why, font(SANS, 23), inner_x2 - cx - 40):
                d.text((cx + 20, cy + 62), line, font=font(SANS, 23), fill=DIM)
                break
            cy += 124
        y += ch + 26
    elif v114:
        # 6-2) v1.14 — 시장 동향·6억대 가격대 필터 차단
        ch = 1330
        card(y, ch)
        cy = y + 30
        d.text((cx, cy), "v1.14 시장 동향·6억대 가격대 글 차단", font=f_card_title, fill=TEXT)
        cy += 54
        for line in wrap_draw(
                d,
                "「부동산앱 매물검색시 블로그 등 부동산 동향으로 두리뭉실 6억대 이런글은 제외해」 — "
                "공인중개사가 쓴 시장 동향 글과 6억대·6~7억 같은 대략적 가격대 표현을 호가에서 뺏습니다.",
                font(SANS, 25), inner_x2 - cx):
            d.text((cx, cy), line, font=font(SANS, 25), fill=DIM)
            cy += 34
        cy += 16
        rows = (
            ("시장 동향 글 제외", "이지영공인중개사사무소 「삼송동부동산, 2026년 12월 분양권·아파트 매매·전월세 시장 동향」", "제외"),
            ("동향·시황 표현", "시장 동향·부동산 동향·거래 동향·전월세 시장·시장 흐름·월간/주간 동향·최근 실거래 자료·시황", "제외"),
            ("6억대 · 6억원대", "가격대 표현은 단일 호가로 파싱하지 않음 (6억대를 6억원 호가로 읽던 오탐 차단)", "제외"),
            ("6억 초반·중반·후반·초중반", "6억 5천대 · 6억대 초반처럼 대략적 가격대를 호가로 읽지 않음", "제외"),
            ("6억~7억 · 6~7억", "금액을 ~ · - 로 이은 범위 표현은 단일 호가가 아님", "제외"),
            ("6억 5,000만원 · 7.2억", "확정 단일 호가는 그대로 통과 — 실제 매물 카드에 표시", "유지"),
            ("v1.13 이하 캐시", "형식 8로 올려 동향·가격대 오탐 카드 첫 실행 시 자동 정리", "정리"),
        )
        for title, why, verdict in rows:
            rounded(d, [cx, cy, inner_x2, cy + 112], radius=18, fill="#F9FAFB", outline=DIVIDER)
            color = STOP if verdict == "제외" else PRIMARY
            d.text((cx + 20, cy + 16), title, font=font(SANS, 28), fill=TEXT if verdict != "제외" else "#9CA3AF")
            tw = d.textlength(verdict, font=font(SANS, 24)) + 30
            rounded(d, [inner_x2 - 18 - tw, cy + 14, inner_x2 - 18, cy + 52], radius=12,
                    fill="#FDECEC" if verdict == "제외" else TAG_LOW)
            d.text((inner_x2 - 18 - tw + 15, cy + 18), verdict, font=font(SANS, 24), fill=color)
            for line in wrap_draw(d, why, font(SANS, 23), inner_x2 - cx - 40):
                d.text((cx + 20, cy + 62), line, font=font(SANS, 23), fill=DIM)
                break
            cy += 124
        y += ch + 26
    elif v113:
        # 6-2) v1.13 — 블로그·웹(온라인 플랫폼) 중개소·직거래 단일 매물 검색
        ch = 1230
        card(y, ch)
        cy = y + 30
        d.text((cx, cy), "v1.13 블로그·웹(온라인 플랫폼) 중개소·직거래 단일 매물 검색", font=f_card_title, fill=TEXT)
        cy += 54
        for line in wrap_draw(
                d,
                "「네이버블로그만 제한하지말고 구글·당근 등 다른 온라인 플랫폼 게시글도 검색해서 찾아」 · "
                "「개인 직거래 제한도 두지마」 — 플랫폼을 가리지 않고 단지명 + 평형/층/동 + 매매 호가 1건을 확인합니다.",
                font(SANS, 25), inner_x2 - cx):
            d.text((cx, cy), line, font=font(SANS, 25), fill=DIM)
            cy += 34
        cy += 16
        rows = (
            ("검색어 · 웹 보완", "`단지명 급매 부동산` + 카카오 웹 문서 검색(티스토리·카페·중개소 홈페이지·당근) 보조", "수정"),
            ("34A · 84A · 7.2억", "평·㎡ 없는 타입 표기와 소수점 억(720,000,000원)을 정확히 인식", "수정"),
            ("중개소 단일 매물", "ㅇㅇ부동산·공인중개사 상호 + 단일 호가 1건 · 시세·경매·뉴스·재테크·모음 글 제외", "유지"),
            ("직거래·당근부동산", "상호가 없어도 단지명 + 평형/층/동 + 호가 1건 + 직거래·당근 표기면 통과", "추가"),
            ("카드 출처줄", "중개소명이 없으면 「직거래 · 출처 글 …」 · 「당근부동산 · 출처 글 …」으로 표시", "추가"),
            ("검색 키 자동 저장", "「지금 한 번 스캔」·「매물 찾기 시작」을 누르면 입력칸 키를 먼저 조용히 저장", "수정"),
            ("급락 카드 문구", "키가 있을 때는 「실거래 급락(참고용 · 과거 거래 기준)」으로만 표시", "수정"),
        )
        for title, why, verdict in rows:
            rounded(d, [cx, cy, inner_x2, cy + 112], radius=18, fill="#F9FAFB", outline=DIVIDER)
            color = STOP if verdict == "제외" else PRIMARY
            d.text((cx + 20, cy + 16), title, font=font(SANS, 28), fill=TEXT if verdict != "제외" else "#9CA3AF")
            tw = d.textlength(verdict, font=font(SANS, 24)) + 30
            rounded(d, [inner_x2 - 18 - tw, cy + 14, inner_x2 - 18, cy + 52], radius=12,
                    fill="#FDECEC" if verdict == "제외" else TAG_LOW)
            d.text((inner_x2 - 18 - tw + 15, cy + 18), verdict, font=font(SANS, 24), fill=color)
            for line in wrap_draw(d, why, font(SANS, 23), inner_x2 - cx - 40):
                d.text((cx + 20, cy + 62), line, font=font(SANS, 23), fill=DIM)
                break
            cy += 124
        y += ch + 26
    elif v112:
        # 6-2) v1.12 — 공인중개사가 쓴 단일 매매 글만 · 10% 이상·급매 키워드 정밀 검증
        ch = 1060
        card(y, ch)
        cy = y + 30
        d.text((cx, cy), "v1.12 공인중개사 단일 매매 글만 급매로", font=f_card_title, fill=TEXT)
        cy += 54
        for line in wrap_draw(
                d,
                "「과거 실거래된 가격을 매물로 등록하는 문제」 · 「작성자가 ㅇㅇ부동산에서 작성한 것만」 · "
                "「10% 이상 급매는 오류일 가능성이 커」 · 「급매·급급매 키워드 글은 조금 더 확인」 — "
                "블로그 매물 오탐을 걸러 냅니다.",
                font(SANS, 25), inner_x2 - cx):
            d.text((cx, cy), line, font=font(SANS, 25), fill=DIM)
            cy += 34
        cy += 16
        rows = (
            ("작성자가 중개소", "ㅇㅇ부동산·공인중개사사무소·중개법인만 — 개인·재테크·분양·경매 블로그 제외", "추가"),
            ("과거 실거래가 글", "실거래가·국토부·시세표·총정리·모음·TOP 글이면 그 숫자는 매물가가 아님", "제외"),
            ("한 단지 한 매매가", "다른 아파트 이름이 함께 나오거나 매매 호가가 2건 이상 나열되면 제외", "제외"),
            ("10% 이상 정밀 검증", "단지명 + 평형/층/동 + 매매 호가 1건 + 시세·분석 낱말 없음까지 확인", "검증"),
            ("급매·급급매 키워드", "무조건 탈락이 아니라 같은 정밀 검증 — 실제 중개소 매물은 통과", "검증"),
            ("카드에 중개소명", "출처 줄이 「청라대박부동산 작성 · 출처 글 2026.12.10 작성」", "추가"),
            ("v1.11 이하 캐시", "형식 7로 올려 중개소 확인 전·과거 실거래가 카드 첫 실행 시 자동 정리", "정리"),
        )
        for title, why, verdict in rows:
            rounded(d, [cx, cy, inner_x2, cy + 112], radius=18, fill="#F9FAFB", outline=DIVIDER)
            color = STOP if verdict == "제외" else PRIMARY
            d.text((cx + 20, cy + 16), title, font=font(SANS, 28), fill=TEXT if verdict != "제외" else "#9CA3AF")
            tw = d.textlength(verdict, font=font(SANS, 24)) + 30
            rounded(d, [inner_x2 - 18 - tw, cy + 14, inner_x2 - 18, cy + 52], radius=12,
                    fill="#FDECEC" if verdict == "제외" else TAG_LOW)
            d.text((inner_x2 - 18 - tw + 15, cy + 18), verdict, font=font(SANS, 24), fill=color)
            for line in wrap_draw(d, why, font(SANS, 23), inner_x2 - cx - 40):
                d.text((cx + 20, cy + 62), line, font=font(SANS, 23), fill=DIM)
                break
            cy += 124
        y += ch + 26
    elif v110:
        # 6-2) v1.10 — 최근 글·실제 매물 글만 · 카드에 출처 글 링크
        ch = 940
        card(y, ch)
        cy = y + 30
        d.text((cx, cy), "v1.10 최근 30일 매물 글만 · 출처 글 링크", font=f_card_title, fill=TEXT)
        cy += 54
        for line in wrap_draw(
                d,
                "「이 매물은 어디서 찾은 거야? 네이버부동산·호갱노노에도 매물 없던데」 — 오래된 글·홍보 칼럼의 숫자를 호가로 읽던 문제를 고치고, 카드마다 그 호가를 적은 원문 글을 붙입니다.",
                font(SANS, 25), inner_x2 - cx):
            d.text((cx, cy), line, font=font(SANS, 25), fill=DIM)
            cy += 34
        cy += 16
        rows = (
            ("최근 30일 글만", "작성일이 없거나 30일이 지난 글의 금액은 호가로 쓰지 않음", "수정"),
            ("홍보·칼럼 글 제외", "'체감 유동성'·입지 분석·청약·전망·총정리 글이 섞이면 그 숫자는 버림", "제외"),
            ("최신순 검색", "네이버 sort=date · 카카오 sort=recency 로 지금 매물 글부터", "수정"),
            ("출처 글 링크", "카드에 작성일(YYYY.MM.DD) + [출처 글] 버튼 — 원문 글로 바로 이동", "추가"),
            ("v1.9 이하 캐시", "형식 6으로 올려 출처 없는 예전 카드 첫 실행 시 자동 정리", "정리"),
        )
        for title, why, verdict in rows:
            rounded(d, [cx, cy, inner_x2, cy + 112], radius=18, fill="#F9FAFB", outline=DIVIDER)
            color = STOP if verdict == "제외" else PRIMARY
            d.text((cx + 20, cy + 16), title, font=font(SANS, 28), fill=TEXT if verdict != "제외" else "#9CA3AF")
            tw = d.textlength(verdict, font=font(SANS, 24)) + 30
            rounded(d, [inner_x2 - 18 - tw, cy + 14, inner_x2 - 18, cy + 52], radius=12,
                    fill="#FDECEC" if verdict == "제외" else TAG_LOW)
            d.text((inner_x2 - 18 - tw + 15, cy + 18), verdict, font=font(SANS, 24), fill=color)
            for line in wrap_draw(d, why, font(SANS, 23), inner_x2 - cx - 40):
                d.text((cx + 20, cy + 62), line, font=font(SANS, 23), fill=DIM)
                break
            cy += 124
        y += ch + 26
    else:
        # 6-2) v1.9 — 급매물=호가 전용 · 실거래가 정확도 수정 설명 카드
        ch = 940
        card(y, ch)
        cy = y + 30
        d.text((cx, cy), "v1.9 급매물은 게시글 호가로만 · 실거래가 정확도 수정", font=f_card_title, fill=TEXT)
        cy += 54
        for line in wrap_draw(
                d,
                "「급매물소개라고 말은 하면서 낮은 실거래가 소개는 뭐야」 / 「아직도 실거래가 틀려」 — 급매 후보는 블로그·웹 게시글의 호가에서만 만들고, 실거래가는 페이지·층·면적·이상치를 고쳐 다시 계산합니다.",
                font(SANS, 25), inner_x2 - cx):
            d.text((cx, cy), line, font=font(SANS, 25), fill=DIM)
            cy += 34
        cy += 16
        rows = (
            ("급매물은 호가만", "키 없이 만든 '최근 3개월 최저 실거래' 카드는 기본으로 만들지 않음", "제외"),
            ("한 달 페이지 전부", "totalCount 만큼 최대 10페이지 — 잘린 거래 없이 기준가 계산", "수정"),
            ("1층 · 상한 이상치", "2층 이상 정상 거래 우선 · 중위가보다 40% 이상 높은 거래도 제외", "수정"),
            ("59.84 · 59.93㎡", "1㎡ 단위로 묶어 같은 타입 표본 합산 (84㎡·59㎡는 분리)", "수정"),
            ("v1.8 이하 캐시", "형식 5로 올려 급락·기준가 오류 카드 첫 실행 시 자동 정리", "정리"),
        )
        for title, why, verdict in rows:
            rounded(d, [cx, cy, inner_x2, cy + 112], radius=18, fill="#F9FAFB", outline=DIVIDER)
            color = STOP if verdict == "제외" else PRIMARY
            d.text((cx + 20, cy + 16), title, font=font(SANS, 28), fill=TEXT if verdict != "제외" else "#9CA3AF")
            tw = d.textlength(verdict, font=font(SANS, 24)) + 30
            rounded(d, [inner_x2 - 18 - tw, cy + 14, inner_x2 - 18, cy + 52], radius=12,
                    fill="#FDECEC" if verdict == "제외" else TAG_LOW)
            d.text((inner_x2 - 18 - tw + 15, cy + 18), verdict, font=font(SANS, 24), fill=color)
            for line in wrap_draw(d, why, font(SANS, 23), inner_x2 - cx - 40):
                d.text((cx + 20, cy + 62), line, font=font(SANS, 23), fill=DIM)
                break
            cy += 124
        y += ch + 26

    # 7) 정보·후원·업데이트 카드
    ch = 740
    card(y, ch)
    cy = y + 30
    d.text((cx, cy), "앱 정보 · 후원", font=f_card_title, fill=TEXT)
    cy += 56
    rounded(d, [cx, cy, inner_x2, cy + 80], radius=22, fill=PRIMARY)
    lab = "카카오페이 후원 QR 열기"
    tw = d.textlength(lab, font=font(SANS, 30))
    d.text(((cx + inner_x2) / 2 - tw / 2, cy + 22), lab, font=font(SANS, 30), fill="#FFFFFF")
    cy += 106

    # v1.2: 업데이트 확인 · 안경 자동 펌업
    d.text((cx, cy), f"최신 버전 사용 중 ({version})", font=font(SANS, 28), fill=TEXT)
    cy += 46
    for lab in ("업데이트 확인 · 자동 펌업", "안경 자동 펌업"):
        rounded(d, [cx, cy, inner_x2, cy + 80], radius=22, fill=SURFACE, outline=PRIMARY, width=2)
        tw = d.textlength(lab, font=font(SANS, 30))
        d.text(((cx + inner_x2) / 2 - tw / 2, cy + 22), lab, font=font(SANS, 30), fill=PRIMARY)
        cy += 94
    # 체크된 체크박스 + 라벨
    d.rounded_rectangle([cx, cy + 4, cx + 36, cy + 40], radius=6, fill=PRIMARY)
    d.line([cx + 8, cy + 22, cx + 16, cy + 31, cx + 29, cy + 13], fill="#FFFFFF", width=5)
    d.text((cx + 50, cy), "연결 시 안경 자동 펌업", font=font(SANS, 26), fill=TEXT)
    cy += 58
    for line in wrap_draw(
            d,
            "릴리스의 sha256.txt 와 내려받은 APK 해시가 같을 때만 설치합니다. APK 는 폰 안에만 저장됩니다.",
            font(SANS, 23), inner_x2 - cx):
        d.text((cx, cy), line, font=font(SANS, 23), fill=DIM)
        cy += 32
    cy += 6
    for line in wrap_draw(
            d,
            "국토교통부 실거래가 공개시스템 Open API · 네이버 검색 Open API · 카카오/다음 검색 API 만 사용합니다. 네이버 부동산·호갱노노는 긁지 않고 바로가기 링크만 제공합니다.",
            font(SANS, 23), inner_x2 - cx):
        d.text((cx, cy), line, font=font(SANS, 23), fill=DIM)
        cy += 32
    d.text((cx, cy + 10), f"v{version} (versionCode {version_code}) · 개인 개발·테스트용 빌드", font=font(SANS, 23), fill=DIM)
    y += ch + 40

    img = img.crop((0, 0, W, min(H, y)))
    out = os.path.join(OUT, out_name)
    img.save(out)
    return out




# ─────────────────────── 수동입력 다이얼로그 (v1.4) ───────────────────────

def build_manual_dialog_preview():
    """「수동입력」을 눌렀을 때 열리는 「자동 스캔 간격 직접 입력」 다이얼로그."""
    W, H = 1080, 940
    img = Image.new("RGB", (W, H), "#D9DDE3")
    d = ImageDraw.Draw(img)
    f_title = font(SANS, 44)
    f_body = font(SANS, 30)
    f_input = font(SANS, 40)
    f_btn = font(SANS, 34)

    dx0, dy0, dx1, dy1 = 90, 90, W - 90, H - 170
    rounded(d, [dx0, dy0, dx1, dy1], radius=32, fill=SURFACE, outline=DIVIDER)
    cx = dx0 + 48
    inner = dx1 - 48
    cy = dy0 + 44
    d.text((cx, cy), "자동 스캔 간격 직접 입력", font=f_title, fill=TEXT)
    cy += 78
    for line in wrap_draw(
            d,
            "며칠마다 매물을 찾을지 1~365 사이로 입력하세요. (예: 3일, 14일, 30일)",
            f_body, inner - cx):
        d.text((cx, cy), line, font=f_body, fill=DIM)
        cy += 44
    cy += 26
    # 입력칸 (커서 포함)
    rounded(d, [cx, cy, inner, cy + 104], radius=16, fill="#F9FAFB", outline=PRIMARY, width=3)
    d.text((cx + 24, cy + 28), "14", font=f_input, fill=TEXT)
    caret_x = cx + 24 + d.textlength("14", font=f_input) + 4
    d.line([caret_x, cy + 26, caret_x, cy + 78], fill=PRIMARY, width=3)
    d.text((inner - 190, cy + 34), "일 수 (1~365)", font=font(SANS, 24), fill="#9CA3AF")
    cy += 128
    d.text((cx, cy), "빈칸 · 0 · 음수 · 365 초과는 저장되지 않습니다", font=font(SANS, 24), fill=DIM)
    cy += 52
    d.text((cx, cy), "저장하면 「현재 14일 간격 (336시간)」으로 바뀝니다", font=font(SANS, 24), fill=DIM)

    # 버튼
    by = dy1 - 140
    d.line([dx0, by - 20, dx1, by - 20], fill=DIVIDER, width=2)
    half = (dx1 - dx0) / 2
    for i, (lab, color) in enumerate((("취소", DIM), ("저장", PRIMARY))):
        bx0 = dx0 + i * half
        tw = d.textlength(lab, font=f_btn)
        d.text((bx0 + half / 2 - tw / 2, by + 26), lab, font=f_btn, fill=color)

    d.text((90, H - 128), "폰 화면 · 자동 스캔 간격 「수동입력」", font=font(SANS, 26), fill="#4B5563")
    d.text((90, H - 88), "1~365일 사이 정수만 저장됩니다 (0일은 「끄기」 칩 사용)", font=font(SANS, 24), fill="#4B5563")

    out = os.path.join(OUT, "preview_phone_v1_4_manual.png")
    img.save(out)
    return out

# ─────────────────────────── v1.16 UI 개편 미리보기 ───────────────────────────
# 폰 단독 앱(안경 연결·음성 검색 삭제) · 심플 메인 화면 · ⚙ 설정 화면
# activity_main.xml / activity_settings.xml / item_deal_card.xml 의 배치·색·문구를 그대로 흉내 낸다.

import math

V116_OUT_REPO = os.path.join(BASE, "screenshots")


def _gear(d, cx, cy, r, color, hole):
    """톱니바퀴 아이콘 — ic_settings.xml 흉내 (이모지 대신 직접 그린다)"""
    for i in range(8):
        ang = math.pi * i / 4
        x1, y1 = cx + math.cos(ang) * (r * 0.82), cy + math.sin(ang) * (r * 0.82)
        x2, y2 = cx + math.cos(ang) * (r * 1.32), cy + math.sin(ang) * (r * 1.32)
        d.line([x1, y1, x2, y2], fill=color, width=max(4, int(r * 0.42)))
    d.ellipse([cx - r, cy - r, cx + r, cy + r], fill=color)
    hr = r * 0.44
    d.ellipse([cx - hr, cy - hr, cx + hr, cy + hr], fill=hole)


def _arrow_back(d, cx, cy, size, color):
    """뒤로가기 화살표 — ic_arrow_back.xml 흉내"""
    d.line([cx + size * 0.55, cy, cx - size * 0.45, cy], fill=color, width=6)
    d.line([cx - size * 0.05, cy - size * 0.5, cx - size * 0.55, cy, cx - size * 0.05, cy + size * 0.5], fill=color, width=6)


def _chips(d, x, y, w, labels, on_index, h=96, gap=12, size=28):
    fnt = font(SANS, size)
    n = len(labels)
    cw = (w - gap * (n - 1)) / n
    for i, lab in enumerate(labels):
        chip(d, x + i * (cw + gap), y, cw, h, lab, i == on_index, fnt)
    return y + h


def _outline_btn(d, x, y, w, h, label, size=32, color=PRIMARY, radius=22):
    rounded(d, [x, y, x + w, y + h], radius=radius, fill=SURFACE, outline=color, width=2)
    fnt = font(SANS, size)
    tw = d.textlength(label, font=fnt)
    d.text((x + (w - tw) / 2, y + (h - size) / 2 - 2), label, font=fnt, fill=color)


def _fill_btn(d, x, y, w, h, label, fill, size=34, color="#FFFFFF", radius=24):
    rounded(d, [x, y, x + w, y + h], radius=radius, fill=fill)
    fnt = font(SANS, size)
    tw = d.textlength(label, font=fnt)
    d.text((x + (w - tw) / 2, y + (h - size) / 2 - 2), label, font=fnt, fill=color)


def _field(d, x, y, w, label, value, secret=True, label_size=26):
    f_label = font(SANS, label_size)
    d.text((x, y), label, font=f_label, fill=DIM)
    iy = y + label_size + 8
    rounded(d, [x, iy, x + w, iy + 110], radius=18, fill="#F9FAFB", outline=DIVIDER)
    d.text((x + 22, iy + 32), value, font=font(SANS, 30), fill=TEXT if not secret else "#4B5563")
    return iy + 110


def _emoji_img(ch, size):
    """NotoColorEmoji(109px) 로 그린 이모지를 size 로 줄여 RGBA 이미지로 돌려준다."""
    try:
        f = ImageFont.truetype("/usr/share/fonts/truetype/noto/NotoColorEmoji.ttf", 109)
        canvas = Image.new("RGBA", (150, 150), (0, 0, 0, 0))
        ImageDraw.Draw(canvas).text((10, 6), ch, font=f, embedded_color=True)
        bbox = canvas.getbbox()
        if bbox is None:
            return None
        return canvas.crop(bbox).resize((size, size), Image.LANCZOS)
    except Exception:
        return None


def _draw_v116_main():
    """v1.16 메인 화면을 그려 (img, ⚙ 버튼 좌표 (gx0, gy0, gb)) 를 돌려준다.

    ① 매물 찾기 시작/종료(+ 지금 한 번 스캔) ② 검색 조건(콤팩트)
    ③ 고급 검색 · 매물 직접 비교 (실거래 급락 스위치 · 단지명/면적/호가 · 비교 · 테스트 알림)
    ④ 급매 후보 결과.
    """
    W = 1080
    pad = 36
    img = Image.new("RGB", (W, 4000), BG)
    d = ImageDraw.Draw(img)
    f_title = font(SANS, 52)
    f_sub = font(SANS, 28)
    f_card_title = font(SANS, 36)
    f_label = font(SANS, 26)
    f_body = font(SANS, 32)
    f_small = font(SANS, 28)
    f_hint = font(SANS, 22)

    # 상태 바
    d.rectangle([0, 0, W, 64], fill=SURFACE)
    d.text((36, 18), "9:41", font=font(SANS, 28), fill=TEXT)
    d.text((W - 180, 18), "Wi-Fi  5G  ▮", font=font(SANS, 26), fill=TEXT)

    # 상단 헤더: Balni 부동산 급매 + 우측 상단 ⚙ 설정 아이콘 버튼
    hy = 86
    d.text((pad, hy), "Balni 부동산 급매", font=f_title, fill=TEXT)
    d.text((pad, hy + 60), "실거래가 대비 급매 감시", font=f_sub, fill=DIM)
    gb = 100
    gx0, gy0 = W - pad - gb, hy + 4
    rounded(d, [gx0, gy0, gx0 + gb, gy0 + gb], radius=24, fill=SURFACE, outline=DIVIDER, width=2)
    _gear(d, gx0 + gb / 2, gy0 + gb / 2, 25, PRIMARY, SURFACE)
    y = hy + 128

    def card(y0, h):
        rounded(d, [pad, y0, W - pad, y0 + h], radius=28, fill=SURFACE, outline=DIVIDER)
        return y0

    cx = pad + 34
    cw = W - 2 * (pad + 34)

    # ① 매물 찾기 시작 / 종료
    ch = 34 + 40 + 24 + 126 + 18 + 98 + 18 + 30 + 34
    card(y, ch)
    cy = y + 34
    d.ellipse([cx, cy + 8, cx + 24, cy + 32], fill=PRIMARY)
    d.text((cx + 36, cy), "매물 찾는 중 · 1일 간격", font=f_body, fill=TEXT)
    cy += 40 + 24
    _fill_btn(d, cx, cy, cw, 126, "매물 찾기 종료", STOP, size=36)
    cy += 126 + 18
    _outline_btn(d, cx, cy, cw, 98, "지금 한 번 스캔", size=32)
    cy += 98 + 18
    d.text((cx, cy), "마지막 스캔: 12-19 07:58 · 단지 6곳 확인 · 급매 후보 1건", font=f_small, fill=DIM)
    y += ch + 28

    # ② 검색 조건 (콤팩트)
    ch = 1034
    card(y, ch)
    cy = y + 34
    d.text((cx, cy), "검색 조건", font=f_card_title, fill=TEXT)
    cy += 38 + 18
    d.text((cx, cy), "실거래가 비교 기간", font=f_label, fill=DIM)
    cy += 30 + 10
    cy = _chips(d, cx, cy, cw, ["6개월", "9개월", "1년"], 2) + 8
    d.text((cx, cy), "2026.01 ~ 2026.12 실거래가와 비교", font=f_hint, fill=DIM)
    cy += 26 + 18
    d.text((cx, cy), "지역", font=f_label, fill=DIM)
    cy += 30 + 10
    fnt = font(SANS, 28)
    n = 3
    cw3 = (cw - 24) / n
    for i, (lab, on) in enumerate([("서울", True), ("인천", True), ("경기", False)]):
        chip(d, cx + i * (cw3 + 12), cy, cw3, 96, lab, on, fnt)
    cy += 96 + 10
    rbtn = 300
    d.text((cx, cy + 24), "인천 서해구·검단구·연수구 외 22곳 (총 25곳)", font=font(SANS, 22), fill=DIM)
    _outline_btn(d, cx + cw - rbtn, cy, rbtn, 70, "구·시 자세히 선택", size=24, radius=18)
    cy += 78 + 18
    d.text((cx, cy), "평형 / 면적", font=f_label, fill=DIM)
    cy += 30 + 10
    cy = _chips(d, cx, cy, cw, ["전체", "20평대", "30평대", "40평+"], 2) + 18
    d.text((cx, cy), "급매 기준 %", font=f_label, fill=DIM)
    cy += 30 + 10
    cy = _chips(d, cx, cy, cw, ["3%", "5%", "7%", "10%"], 1) + 18
    d.text((cx, cy), "자동 스캔 간격", font=f_label, fill=DIM)
    cy += 30 + 10
    cy = _chips(d, cx, cy, cw, ["하루", "일주일", "수동입력", "끄기"], 0) + 10
    d.text((cx, cy), "현재 1일 간격 (24시간)", font=f_hint, fill=DIM)
    y += ch + 28

    # ③ 고급 검색 · 매물 직접 비교 (v1.16: 메인으로 복귀 — 콤팩트하게)
    hint_drop = wrap_draw(
        d,
        "켜면 급매물 뒤에 「최근 3개월 최저 실거래 vs 직전 평균」 카드가 함께 올라옵니다. 매물이 아니라 지난 거래이므로 기본은 꺼져 있습니다.",
        f_hint, cw)
    ch = 34 + 38 + 10 + 48 + len(hint_drop) * 26 + 18 + 14
    ch += 30 + 10 + 104 + 12 + 104 + 14 + 104 + 14 + 84 + 34
    card(y, ch)
    cy = y + 34
    d.text((cx, cy), "고급 검색 · 매물 직접 비교", font=f_card_title, fill=TEXT)
    cy += 38 + 10
    cy = switch_row(d, cx, cy, cw, "실거래 급락도 함께 보기 (고급 · 기본 꺼짐)", False, size=26) + 8
    for line in hint_drop:
        d.text((cx, cy), line, font=f_hint, fill=DIM)
        cy += 26
    cy += 18
    d.line([cx, cy, cx + cw, cy], fill=DIVIDER, width=2)
    cy += 14
    d.text((cx, cy), "매물 직접 비교", font=font(SANS, 30), fill=TEXT)
    cy += 34 + 8
    rounded(d, [cx, cy, cx + cw, cy + 104], radius=18, fill="#F9FAFB", outline=DIVIDER)
    d.text((cx + 22, cy + 30), "단지명", font=font(SANS, 28), fill="#9CA3AF")
    cy += 104 + 12
    # activity_main.xml: inputArea layout_weight=1 · inputAsking layout_weight=1.2 (간격 6dp)
    field_w = (cw - 16) * (1 / 2.2)
    rounded(d, [cx, cy, cx + field_w, cy + 104], radius=18, fill="#F9FAFB", outline=DIVIDER)
    d.text((cx + 22, cy + 30), "전용면적(㎡)", font=font(SANS, 28), fill="#9CA3AF")
    rounded(d, [cx + field_w + 16, cy, cx + cw, cy + 104], radius=18, fill="#F9FAFB", outline=DIVIDER)
    d.text((cx + field_w + 38, cy + 30), "매물 호가(만원)", font=font(SANS, 28), fill="#9CA3AF")
    cy += 104 + 14
    _fill_btn(d, cx, cy, cw, 104, "실거래가와 비교", PRIMARY, size=30)
    cy += 104 + 14
    _outline_btn(d, cx, cy, cw, 84, "테스트 알림", size=28)
    cy += 84 + 34
    y += ch + 28

    # ④ 결과값: 급매 후보
    # 후보 카드(측정 먼저)
    inner_x = cx + 29
    inner_w = cw - 58
    loc = "인천 검단구 당하동"
    apt = "호반써밋1차"
    badge = "16.3% 낮음"
    area_text = "35평형 · 84.97㎡ · 34A 타입(30평대)"
    price = "매물 7억 2,000만원"
    compare_text = "2026.12.05 실거래 8억 6,000만원 대비 1억 4,000만원(16.3%) 낮음"
    review_text = "실거주 후기: 지하철역까지 도보 5분, 단지 안이 조용하고 주차 공간이 넉넉합니다."
    src_text = "당근부동산 · 출처 글 2026.12.16 작성"
    trades_text = "최근 실거래: 2026.12.05 8억 6,000만원 · 2026.11.12 8억 6,000만원"

    f26, f23 = font(SANS, 26), font(SANS, 23)
    cmp_lines = wrap_draw(d, compare_text, f26, inner_w)
    rev_lines = wrap_draw(d, review_text, f26, inner_w)
    card_h = 29 + 52 + 44 + 36 + 60 + 36 * len(cmp_lines) + 36 * len(rev_lines) + 6 + 54 + 36 + 68 + 29

    ch = 34 + 38 + 18 + card_h + 34
    card(y, ch)
    cy = y + 34
    d.text((cx, cy), "급매 후보", font=f_card_title, fill=TEXT)
    cy += 38 + 18
    rounded(d, [cx, cy, cx + cw, cy + card_h], radius=20, fill="#F9FAFB", outline=DIVIDER)
    iy = cy + 29
    lw = d.textlength(loc, font=f26) + 32
    rounded(d, [inner_x, iy - 4, inner_x + lw, iy + 40], radius=12, fill="#EFF3F6", outline="#D8DEE6")
    d.text((inner_x + 16, iy + 2), loc, font=f26, fill=PRIMARY_DARK)
    iy += 52
    d.text((inner_x, iy), apt, font=font(SANS, 34), fill=TEXT)
    bw = d.textlength(badge, font=f26) + 32
    rounded(d, [inner_x + inner_w - bw, iy - 4, inner_x + inner_w, iy + 40], radius=12, fill=TAG_LOW)
    d.text((inner_x + inner_w - bw + 16, iy + 2), badge, font=f26, fill=PRIMARY)
    iy += 44
    d.text((inner_x, iy), area_text, font=f26, fill=DIM)
    iy += 36
    d.text((inner_x, iy), price, font=font(SANS, 46), fill=TEXT)
    iy += 60
    for line in cmp_lines:
        d.text((inner_x, iy), line, font=f26, fill=PRIMARY)
        iy += 36
    for line in rev_lines:
        d.text((inner_x, iy), line, font=f26, fill=DIM)
        iy += 36
    iy += 6
    d.text((inner_x, iy + 12), src_text, font=f23, fill=DIM)
    lab_src = "[출처 글]"
    sw = d.textlength(lab_src, font=f23) + 30
    sx = inner_x + inner_w - sw
    rounded(d, [sx, iy, sx + sw, iy + 46], radius=16, fill=SURFACE, outline=PRIMARY, width=2)
    d.text((sx + 15, iy + 11), lab_src, font=f23, fill=PRIMARY)
    iy += 54
    d.text((inner_x, iy), trades_text, font=f23, fill=DIM)
    iy += 36
    bw2 = (inner_w - 24) / 3
    for i, lab in enumerate(["네이버부동산", "호갱노노", "평면도·후기"]):
        bx = inner_x + i * (bw2 + 12)
        rounded(d, [bx, iy, bx + bw2, iy + 68], radius=18, fill=SURFACE, outline=PRIMARY, width=2)
        tw = d.textlength(lab, font=font(SANS, 24))
        d.text((bx + (bw2 - tw) / 2, iy + 20), lab, font=font(SANS, 24), fill=PRIMARY)
    y += ch + 24

    img = img.crop((0, 0, W, int(y)))
    return img, (gx0, gy0, gb)


def build_v116_main_preview():
    """v1.16 메인 — ① 검색 시작/종료 ② 검색 조건 ③ 고급 검색·매물 직접 비교 ④ 급매 후보 + 우측 상단 ⚙."""
    img, _ = _draw_v116_main()
    out = os.path.join(OUT, "preview_phone_v1_16_main.png")
    img.save(out)
    os.makedirs(V116_OUT_REPO, exist_ok=True)
    img.save(os.path.join(V116_OUT_REPO, "preview_phone_v1_16_main.png"))
    return out


def build_v116_settings_preview():
    """v1.16 ⚙ 를 누르면 메인 상단 우측 ⚙ 바로 아래에 뜨는 둥근 흰색 드롭다운 팝업 3줄.

    🔑 API 입력 · 🔄 펌업 (업데이트) · ☕ 후원하기 — 각 줄을 누르면 그 화면이 바로 열린다.
    """
    from PIL import ImageFilter

    main_img, (gx0, gy0, gb) = _draw_v116_main()
    W, H = main_img.size
    img = main_img.convert("RGBA")

    # 팝업 크기·위치 (⚙ 버튼 오른쪽 끝에 맞춰 그 바로 아래에 뜬다)
    pw, rh, pad_v = 560, 132, 14
    ph = pad_v * 2 + rh * 3
    right = W - 36
    left = right - pw
    top = gy0 + gb + 14

    # 은은한 그림자
    shadow = Image.new("RGBA", img.size, (0, 0, 0, 0))
    sd = ImageDraw.Draw(shadow)
    sd.rounded_rectangle([left, top + 12, left + pw, top + 12 + ph], radius=40, fill=(0, 0, 0, 72))
    shadow = shadow.filter(ImageFilter.GaussianBlur(18))
    img = Image.alpha_composite(img, shadow)

    d = ImageDraw.Draw(img)
    rounded(d, [left, top, left + pw, top + ph], radius=40, fill=SURFACE)
    d.rounded_rectangle([left, top, left + pw, top + ph], radius=40, outline="#ECEFF1", width=2)

    rows = [("🔑", "API 입력"), ("🔄", "펌업 (업데이트)"), ("☕", "후원하기")]
    f_row = font(SANS, 40)
    for i, (emoji, label) in enumerate(rows):
        ry = top + pad_v + i * rh
        mid = ry + rh / 2
        em = _emoji_img(emoji, 46)
        tx = left + 46
        if em is not None:
            img.paste(em, (int(tx), int(mid - 23)), em)
        tx += 46 + 24
        d.text((tx, mid - 26), label, font=f_row, fill=TEXT)

    out = os.path.join(OUT, "preview_phone_v1_16_settings.png")
    final = img.convert("RGB")
    final.save(out)
    os.makedirs(V116_OUT_REPO, exist_ok=True)
    final.save(os.path.join(V116_OUT_REPO, "preview_phone_v1_16_settings.png"))
    return out


# ─────────────────────────── v1.17 미리보기 ───────────────────────────
# 「검색 조건도 ⚙ 설정 안으로」
#  · 메인: ① 매물 찾기 + 지금 한 번 스캔 + 마지막 스캔 + **조건 1줄 요약** ② 고급 검색 · 매물 직접 비교 ③ 급매 후보
#  · ⚙ 드롭다운 4줄: 🔎 검색 조건 · 🔑 API 입력 · 🔄 펌업 (업데이트) · ☕ 후원하기
#  · 🔎 검색 조건 화면: 기간 · 지역(서울/인천/경기 + 구·시 자세히) · 평형/면적 · 급매 기준 % · 자동 스캔 간격
# activity_main.xml / activity_settings.xml / popup_settings_menu.xml 의 배치·색·문구를 그대로 흉내 낸다.

V117_SUMMARY = "조건: 1년 · 서울/인천 25곳 · 30평대 · 5% · 1일 간격"


def _draw_v117_main():
    """v1.17 메인 화면을 그려 (img, ⚙ 버튼 좌표 (gx0, gy0, gb)) 를 돌려준다.

    ① 매물 찾기 시작/종료(+ 지금 한 번 스캔) + 마지막 스캔 + 현재 검색 조건 1줄 요약
    ② 고급 검색 · 매물 직접 비교 (실거래 급락 스위치 · 단지명/면적/호가 · 비교 · 테스트 알림)
    ③ 급매 후보 결과
    검색 조건 카드는 없다 — ⚙ → 🔎 검색 조건 화면으로 옮겼다.
    """
    W = 1080
    pad = 36
    img = Image.new("RGB", (W, 4000), BG)
    d = ImageDraw.Draw(img)
    f_title = font(SANS, 52)
    f_sub = font(SANS, 28)
    f_card_title = font(SANS, 36)
    f_label = font(SANS, 26)
    f_body = font(SANS, 32)
    f_small = font(SANS, 28)
    f_hint = font(SANS, 22)

    # 상태 바
    d.rectangle([0, 0, W, 64], fill=SURFACE)
    d.text((36, 18), "9:41", font=font(SANS, 28), fill=TEXT)
    d.text((W - 180, 18), "Wi-Fi  5G  ▮", font=font(SANS, 26), fill=TEXT)

    # 상단 헤더: Balni 부동산 급매 + 우측 상단 ⚙ 설정 아이콘 버튼
    hy = 86
    d.text((pad, hy), "Balni 부동산 급매", font=f_title, fill=TEXT)
    d.text((pad, hy + 60), "실거래가 대비 급매 감시", font=f_sub, fill=DIM)
    gb = 100
    gx0, gy0 = W - pad - gb, hy + 4
    rounded(d, [gx0, gy0, gx0 + gb, gy0 + gb], radius=24, fill=SURFACE, outline=DIVIDER, width=2)
    _gear(d, gx0 + gb / 2, gy0 + gb / 2, 25, PRIMARY, SURFACE)
    y = hy + 128

    def card(y0, h):
        rounded(d, [pad, y0, W - pad, y0 + h], radius=28, fill=SURFACE, outline=DIVIDER)
        return y0

    cx = pad + 34
    cw = W - 2 * (pad + 34)

    # ① 매물 찾기 시작 / 종료 (+ 지금 한 번 스캔) + 마지막 스캔 + 조건 1줄 요약
    ch = 34 + 40 + 24 + 126 + 18 + 98 + 18 + 30 + 16 + 54 + 34
    card(y, ch)
    cy = y + 34
    d.ellipse([cx, cy + 8, cx + 24, cy + 32], fill=PRIMARY)
    d.text((cx + 36, cy), "매물 찾는 중 · 1일 간격", font=f_body, fill=TEXT)
    cy += 40 + 24
    _fill_btn(d, cx, cy, cw, 126, "매물 찾기 종료", STOP, size=36)
    cy += 126 + 18
    _outline_btn(d, cx, cy, cw, 98, "지금 한 번 스캔", size=32)
    cy += 98 + 18
    d.text((cx, cy), "마지막 스캔: 12-19 07:58 · 단지 6곳 확인 · 급매 후보 1건", font=f_small, fill=DIM)
    cy += 30 + 16
    # v1.17 — 검색 조건 카드 대신 1줄 요약 (bg_chip_off: 회색 칩 배경 · primary_dark · 한 줄)
    rounded(d, [cx, cy, cx + cw, cy + 54], radius=18, fill=CHIP_BG, outline=DIVIDER)
    d.text((cx + 18, cy + 12), V117_SUMMARY, font=font(SANS, 25), fill=PRIMARY_DARK)
    cy += 54 + 34
    y += ch + 28

    # ② 고급 검색 · 매물 직접 비교
    hint_drop = wrap_draw(
        d,
        "켜면 급매물 뒤에 「최근 3개월 최저 실거래 vs 직전 평균」 카드가 함께 올라옵니다. 매물이 아니라 지난 거래이므로 기본은 꺼져 있습니다.",
        f_hint, cw)
    ch = 34 + 38 + 10 + 48 + len(hint_drop) * 26 + 18 + 14
    ch += 30 + 10 + 104 + 12 + 104 + 14 + 104 + 14 + 84 + 34
    card(y, ch)
    cy = y + 34
    d.text((cx, cy), "고급 검색 · 매물 직접 비교", font=f_card_title, fill=TEXT)
    cy += 38 + 10
    cy = switch_row(d, cx, cy, cw, "실거래 급락도 함께 보기 (고급 · 기본 꺼짐)", False, size=26) + 8
    for line in hint_drop:
        d.text((cx, cy), line, font=f_hint, fill=DIM)
        cy += 26
    cy += 18
    d.line([cx, cy, cx + cw, cy], fill=DIVIDER, width=2)
    cy += 14
    d.text((cx, cy), "매물 직접 비교", font=font(SANS, 30), fill=TEXT)
    cy += 34 + 8
    rounded(d, [cx, cy, cx + cw, cy + 104], radius=18, fill="#F9FAFB", outline=DIVIDER)
    d.text((cx + 22, cy + 30), "단지명", font=font(SANS, 28), fill="#9CA3AF")
    cy += 104 + 12
    field_w = (cw - 16) * (1 / 2.2)
    rounded(d, [cx, cy, cx + field_w, cy + 104], radius=18, fill="#F9FAFB", outline=DIVIDER)
    d.text((cx + 22, cy + 30), "전용면적(㎡)", font=font(SANS, 28), fill="#9CA3AF")
    rounded(d, [cx + field_w + 16, cy, cx + cw, cy + 104], radius=18, fill="#F9FAFB", outline=DIVIDER)
    d.text((cx + field_w + 38, cy + 30), "매물 호가(만원)", font=font(SANS, 28), fill="#9CA3AF")
    cy += 104 + 14
    _fill_btn(d, cx, cy, cw, 104, "실거래가와 비교", PRIMARY, size=30)
    cy += 104 + 14
    _outline_btn(d, cx, cy, cw, 84, "테스트 알림", size=28)
    cy += 84 + 34
    y += ch + 28

    # ③ 결과값: 급매 후보
    inner_x = cx + 29
    inner_w = cw - 58
    loc = "인천 검단구 당하동"
    apt = "호반써밋1차"
    badge = "16.3% 낮음"
    area_text = "35평형 · 84.97㎡ · 34A 타입(30평대)"
    price = "매물 7억 2,000만원"
    compare_text = "2026.12.05 실거래 8억 6,000만원 대비 1억 4,000만원(16.3%) 낮음"
    review_text = "실거주 후기: 지하철역까지 도보 5분, 단지 안이 조용하고 주차 공간이 넉넉합니다."
    src_text = "당근부동산 · 출처 글 2026.12.16 작성"
    trades_text = "최근 실거래: 2026.12.05 8억 6,000만원 · 2026.11.12 8억 6,000만원"

    f26, f23 = font(SANS, 26), font(SANS, 23)
    cmp_lines = wrap_draw(d, compare_text, f26, inner_w)
    rev_lines = wrap_draw(d, review_text, f26, inner_w)
    card_h = 29 + 52 + 44 + 36 + 60 + 36 * len(cmp_lines) + 36 * len(rev_lines) + 6 + 54 + 36 + 68 + 29

    ch = 34 + 38 + 18 + card_h + 34
    card(y, ch)
    cy = y + 34
    d.text((cx, cy), "급매 후보", font=f_card_title, fill=TEXT)
    cy += 38 + 18
    rounded(d, [cx, cy, cx + cw, cy + card_h], radius=20, fill="#F9FAFB", outline=DIVIDER)
    iy = cy + 29
    lw = d.textlength(loc, font=f26) + 32
    rounded(d, [inner_x, iy - 4, inner_x + lw, iy + 40], radius=12, fill="#EFF3F6", outline="#D8DEE6")
    d.text((inner_x + 16, iy + 2), loc, font=f26, fill=PRIMARY_DARK)
    iy += 52
    d.text((inner_x, iy), apt, font=font(SANS, 34), fill=TEXT)
    bw = d.textlength(badge, font=f26) + 32
    rounded(d, [inner_x + inner_w - bw, iy - 4, inner_x + inner_w, iy + 40], radius=12, fill=TAG_LOW)
    d.text((inner_x + inner_w - bw + 16, iy + 2), badge, font=f26, fill=PRIMARY)
    iy += 44
    d.text((inner_x, iy), area_text, font=f26, fill=DIM)
    iy += 36
    d.text((inner_x, iy), price, font=font(SANS, 46), fill=TEXT)
    iy += 60
    for line in cmp_lines:
        d.text((inner_x, iy), line, font=f26, fill=PRIMARY)
        iy += 36
    for line in rev_lines:
        d.text((inner_x, iy), line, font=f26, fill=DIM)
        iy += 36
    iy += 6
    d.text((inner_x, iy + 12), src_text, font=f23, fill=DIM)
    lab_src = "[출처 글]"
    sw = d.textlength(lab_src, font=f23) + 30
    sx = inner_x + inner_w - sw
    rounded(d, [sx, iy, sx + sw, iy + 46], radius=16, fill=SURFACE, outline=PRIMARY, width=2)
    d.text((sx + 15, iy + 11), lab_src, font=f23, fill=PRIMARY)
    iy += 54
    d.text((inner_x, iy), trades_text, font=f23, fill=DIM)
    iy += 36
    bw2 = (inner_w - 24) / 3
    for i, lab in enumerate(["네이버부동산", "호갱노노", "평면도·후기"]):
        bx = inner_x + i * (bw2 + 12)
        rounded(d, [bx, iy, bx + bw2, iy + 68], radius=18, fill=SURFACE, outline=PRIMARY, width=2)
        tw = d.textlength(lab, font=font(SANS, 24))
        d.text((bx + (bw2 - tw) / 2, iy + 20), lab, font=font(SANS, 24), fill=PRIMARY)
    y += ch + 24

    img = img.crop((0, 0, W, int(y)))
    return img, (gx0, gy0, gb)


def _draw_v117_popup_over_main():
    """v1.17 메인 위에 ⚙ 드롭다운 팝업 4줄을 띄운 합성 화면."""
    from PIL import ImageFilter

    main_img, (gx0, gy0, gb) = _draw_v117_main()
    W, H = main_img.size
    img = main_img.convert("RGBA")

    pw, rh, pad_v = 560, 132, 14
    ph = pad_v * 2 + rh * 4
    right = W - 36
    left = right - pw
    top = gy0 + gb + 14

    shadow = Image.new("RGBA", img.size, (0, 0, 0, 0))
    sd = ImageDraw.Draw(shadow)
    sd.rounded_rectangle([left, top + 12, left + pw, top + 12 + ph], radius=40, fill=(0, 0, 0, 72))
    shadow = shadow.filter(ImageFilter.GaussianBlur(18))
    img = Image.alpha_composite(img, shadow)

    d = ImageDraw.Draw(img)
    rounded(d, [left, top, left + pw, top + ph], radius=40, fill=SURFACE)
    d.rounded_rectangle([left, top, left + pw, top + ph], radius=40, outline="#ECEFF1", width=2)

    rows = [("🔎", "검색 조건"), ("🔑", "API 입력"), ("🔄", "펌업 (업데이트)"), ("☕", "후원하기")]
    f_row = font(SANS, 40)
    for i, (emoji, label) in enumerate(rows):
        ry = top + pad_v + i * rh
        mid = ry + rh / 2
        em = _emoji_img(emoji, 46)
        tx = left + 46
        if em is not None:
            img.paste(em, (int(tx), int(mid - 23)), em)
        tx += 46 + 24
        d.text((tx, mid - 26), label, font=f_row, fill=TEXT)
    return img.convert("RGB")


def _draw_v117_conditions_screen():
    """SettingsActivity PANEL_CONDITIONS — v1.17 🔎 검색 조건 화면 (메인에서 옮겨 온 다섯 조건)."""
    W = 1080
    pad = 36
    img = Image.new("RGB", (W, 3000), BG)
    d = ImageDraw.Draw(img)
    f_title = font(SANS, 50)
    f_card_title = font(SANS, 36)
    f_label = font(SANS, 26)
    f_hint = font(SANS, 22)

    # 상태 바
    d.rectangle([0, 0, W, 64], fill=SURFACE)
    d.text((36, 18), "9:41", font=font(SANS, 28), fill=TEXT)
    d.text((W - 180, 18), "Wi-Fi  5G  ▮", font=font(SANS, 26), fill=TEXT)

    # 헤더: 뒤로가기 버튼 + 🔎 검색 조건
    hy = 82
    bb = 96
    rounded(d, [pad, hy, pad + bb, hy + bb], radius=24, fill=SURFACE, outline=DIVIDER, width=2)
    _arrow_back(d, pad + bb / 2, hy + bb / 2, 40, TEXT)
    em = _emoji_img("🔎", 52)
    tx = pad + bb + 26
    if em is not None:
        img.paste(em, (int(tx), int(hy + bb / 2 - 26)), em)
    d.text((tx + 62, hy + 16), "검색 조건", font=f_title, fill=TEXT)

    y = hy + bb + 30
    cx = pad + 34
    cw = W - 2 * (pad + 34)

    # 카드 (panelConditions, bg_card)
    rounded(d, [pad, y, W - pad, y + 1620], radius=28, fill=SURFACE, outline=DIVIDER)
    cy = y + 34
    d.text((cx, cy), "검색 조건", font=f_card_title, fill=TEXT)
    cy += 38 + 18

    d.text((cx, cy), "실거래가 비교 기간", font=f_label, fill=DIM)
    cy += 30 + 10
    cy = _chips(d, cx, cy, cw, ["6개월", "9개월", "1년"], 2) + 8
    d.text((cx, cy), "2026.01 ~ 2026.12 (1년) 실거래가와 비교", font=f_hint, fill=DIM)
    cy += 26 + 18

    d.text((cx, cy), "지역", font=f_label, fill=DIM)
    cy += 30 + 10
    fnt = font(SANS, 28)
    cw3 = (cw - 24) / 3
    for i, (lab, on) in enumerate([("서울", True), ("인천", True), ("경기", False)]):
        chip(d, cx + i * (cw3 + 12), cy, cw3, 96, lab, on, fnt)
    cy += 96 + 10
    rbtn = 300
    d.text((cx, cy + 24), "서울 강남구, 서울 송파구, 인천 연수구 외 22곳 (총 25곳)", font=font(SANS, 22), fill=DIM)
    _outline_btn(d, cx + cw - rbtn, cy, rbtn, 70, "구·시 자세히 선택", size=24, radius=18)
    cy += 78 + 18

    d.text((cx, cy), "평형 / 면적", font=f_label, fill=DIM)
    cy += 30 + 10
    cy = _chips(d, cx, cy, cw, ["전체", "20평대", "30평대", "40평+"], 2) + 18

    d.text((cx, cy), "급매 기준 %", font=f_label, fill=DIM)
    cy += 30 + 10
    cy = _chips(d, cx, cy, cw, ["3%", "5%", "7%", "10%"], 1) + 18

    d.text((cx, cy), "자동 스캔 간격", font=f_label, fill=DIM)
    cy += 30 + 10
    cy = _chips(d, cx, cy, cw, ["하루", "일주일", "수동입력", "끄기"], 0) + 10
    d.text((cx, cy), "현재 1일 간격 (24시간)", font=f_hint, fill=DIM)
    cy += 26 + 18

    for line in wrap_draw(
            d,
            "기준가 대비 25% 이상 낮은 거래·호가는 이상치(전세·오타·다른 단지)로 보고 제외합니다 · 실제 급매 3~24%만 알립니다",
            f_hint, cw):
        d.text((cx, cy), line, font=f_hint, fill=DIM)
        cy += 26
    cy += 20

    # 아래쪽: 변경 후 안내 (뒤로가기로 메인에 돌아오면 요약·주기 반영)
    rounded(d, [cx, cy, cx + cw, cy + 180], radius=20, fill=CHIP_BG, outline=DIVIDER)
    d.text((cx + 22, cy + 20), "바꾸고 뒤로가기로 돌아오면 메인의 조건 1줄 요약이 바로 바뀝니다.", font=font(SANS, 24), fill=PRIMARY_DARK)
    d.text((cx + 22, cy + 64), "자동 스캔 간격을 바꾸면 다음 스캔 예약도 새 간격으로 다시 잡습니다.", font=font(SANS, 24), fill=PRIMARY_DARK)
    d.text((cx + 22, cy + 116), f"메인 요약 예: {V117_SUMMARY}", font=font(SANS, 22), fill=DIM)
    cy += 180 + 30

    img = img.crop((0, 0, W, int(cy)))
    return img


def build_v117_main_preview():
    """v1.17 메인 — ① 매물 찾기 + 조건 1줄 요약 ② 고급 검색 · 매물 직접 비교 ③ 급매 후보."""
    img, _ = _draw_v117_main()
    out = os.path.join(OUT, "preview_phone_v1_17_main.png")
    img.save(out)
    os.makedirs(V116_OUT_REPO, exist_ok=True)
    img.save(os.path.join(V116_OUT_REPO, "preview_phone_v1_17_main.png"))
    # 최신 메인 사본
    img.save(os.path.join(V116_OUT_REPO, "preview_phone_v1.png"))
    img.save(os.path.join(OUT, "preview_phone_v1.png"))
    return out


def build_v117_settings_preview():
    """v1.17 설정 — 왼쪽: ⚙ 드롭다운 팝업 4줄(🔎 검색 조건 · 🔑 API 입력 · 🔄 펌업 (업데이트) · ☕ 후원하기)
    오른쪽: 🔎 검색 조건 화면(기간 · 지역 · 평형/면적 · 급매 기준 % · 자동 스캔 간격)."""
    left_img = _draw_v117_popup_over_main()
    right_img = _draw_v117_conditions_screen()

    pad, caption_h, gap = 36, 104, 36
    W = pad * 2 + left_img.width + gap + right_img.width
    top = pad + caption_h
    H = top + max(left_img.height, right_img.height) + pad + 56
    img = Image.new("RGB", (W, H), "#101214")
    d = ImageDraw.Draw(img)
    d.text((pad, 20), "Balni 부동산 급매 v1.17 — 설정 드롭다운 4줄 · 검색 조건 화면", font=font(SANS, 30), fill="#FFFFFF")
    d.text((pad, 64),
           "왼쪽: 메인 우측 상단 설정 버튼을 누르면 뜨는 팝업(검색 조건 · API 입력 · 펌업 · 후원하기)  ·  오른쪽: 검색 조건 화면(메인에서 옮겨 온 다섯 조건)",
           font=font(SANS, 22), fill="#9AA3AE")
    img.paste(left_img, (pad, top))
    img.paste(right_img, (pad + left_img.width + gap, top))
    d.rectangle([pad - 2, top - 2, pad + left_img.width + 1, top + left_img.height + 1], outline="#2A2F35")
    rx = pad + left_img.width + gap
    d.rectangle([rx - 2, top - 2, rx + right_img.width + 1, top + right_img.height + 1], outline="#2A2F35")
    d.text((pad, H - 44), "메인 요약 1줄: 조건: 1년 · 서울/인천 25곳 · 30평대 · 5% · 1일 간격  —  바꾸고 뒤로가기로 돌아오면 onResume 에서 요약·스캔 주기(rescheduleInterval)를 다시 맞춥니다",
           font=font(SANS, 22), fill="#9AA3AE")

    out = os.path.join(OUT, "preview_phone_v1_17_settings.png")
    img.save(out)
    os.makedirs(V116_OUT_REPO, exist_ok=True)
    img.save(os.path.join(V116_OUT_REPO, "preview_phone_v1_17_settings.png"))
    return out


if __name__ == "__main__":
    os.makedirs(OUT, exist_ok=True)
    print(build_phone_preview())
    print(build_phone_preview(version="1.10", version_code=11, out_name="preview_phone_v1_10.png", v110=True))
    print(build_phone_preview(version="1.12", version_code=13, out_name="preview_phone_v1_12.png", v112=True))
    print(build_phone_preview(version="1.13", version_code=14, out_name="preview_phone_v1_13.png", v113=True))
    print(build_phone_preview(version="1.14", version_code=15, out_name="preview_phone_v1_14.png", v114=True))
    print(build_phone_preview(version="1.15", version_code=16, out_name="preview_phone_v1_15.png", v115=True))
    print(build_manual_dialog_preview())
    print(build_glasses_preview())
    print(build_v116_main_preview())
    print(build_v116_settings_preview())
    print(build_v117_main_preview())
    print(build_v117_settings_preview())
