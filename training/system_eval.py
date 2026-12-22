"""재현율 높이기 실험 (재학습 없음)
 1) 기준점 다시 고르기: 검증셋(2026.1~4)에서 고르고, 시험셋(2026.5~10)에서 확인한다.
 2) 서비스 전체 재현율: AI + 피싱 목록 + 규칙 + 유명 사이트 상한 + 공식 주소를 서버와 같은 순서로 적용.
    - 피싱 목록은 '시험 기간 전(~2026.4)에 알려진 피싱'만으로 다시 만든다(미래 답 섞임 방지).
    - 네트워크가 필요한 단계(단축 URL 풀기, DNS·등록일 조회)는 빼므로 실제보다 낮게 나오는 '보수적' 값.
실행(score_splits.py 다음): python system_eval.py
결과: out/system_eval.json"""
import csv
import json
import sys
from collections import Counter
from pathlib import Path

import numpy as np

ROOT = Path(__file__).resolve().parent
sys.path.insert(0, str(ROOT.parent / 'server'))
from app import rules  # noqa: E402
from app.checker import CAUTION_MAX, calibrate, grade, rule_floor  # noqa: E402
from app.normalize import host_of, registered_domain  # noqa: E402
from prepare_data import SHARED_HOSTING  # noqa: E402

DATA = ROOT / 'data' / 'v2'
SERVER_DATA = ROOT.parent / 'server' / 'data'


def read(name):
    return list(csv.DictReader(open(DATA / name, encoding='utf-8')))


def lines(p):
    return {l.strip().lower() for l in open(p, encoding='utf-8') if l.strip() and not l.startswith('#')}


def ai_only(p, y, thr):
    pred = p >= thr
    tp = int((pred & (y == 1)).sum()); fn = int((~pred & (y == 1)).sum())
    fp = int((pred & (y == 0)).sum()); tn = int((~pred & (y == 0)).sum())
    return {'threshold': thr, 'recall': tp / (tp + fn), 'fpr': fp / (fp + tn), 'precision': tp / max(1, tp + fp)}


def main():
    val, test = read('val.csv'), read('test.csv')
    pv, pt = np.load(ROOT / 'out' / 'probs_val.npy'), np.load(ROOT / 'out' / 'probs_test.npy')
    yv = np.array([int(r['label']) for r in val]); yt = np.array([int(r['label']) for r in test])
    assert len(pv) == len(val) and len(pt) == len(test)
    out = {}

    # ---- 1) 기준점 ----
    grid = [0.002, 0.005, 0.01, 0.02, 0.03, 0.05, 0.1, 0.2, 0.3, 0.5]
    out['threshold_sweep'] = [{'threshold': t, 'val': ai_only(pv, yv, t), 'test': ai_only(pt, yt, t)} for t in grid]
    fine = sorted(set(np.round(np.concatenate([np.linspace(0.001, 0.05, 50), np.linspace(0.05, 0.5, 46)]), 4)))
    picks = {}
    for cap in (0.02, 0.03, 0.05):
        ok = [t for t in fine if ai_only(pv, yv, t)['fpr'] <= cap]
        best = max(ok, key=lambda t: (ai_only(pv, yv, t)['recall'], t)) if ok else None
        picks[f'val_fpr<={cap}'] = {'threshold': best, 'val': ai_only(pv, yv, best), 'test': ai_only(pt, yt, best)} if best else None
    out['threshold_picks'] = picks

    # ---- 2) 서비스 전체(네트워크 없는 단계만) ----
    whitelist = lines(SERVER_DATA / 'whitelist.txt')
    popular = lines(SERVER_DATA / 'popular_domains.txt')

    def official(h):
        return h in whitelist or registered_domain(h) in whitelist or any(w.startswith('.') and h.endswith(w) for w in whitelist)

    # 시험 기간 전에 알려진 피싱으로만 목록 만들기(서버 목록 만드는 규칙과 같게)
    black_dom, black_url = set(), set()
    for r in read('train.csv') + val:
        if r['label'] != '1':
            continue
        h = host_of('http://' + r['url']); reg = registered_domain(h)
        if reg in SHARED_HOSTING or h in SHARED_HOSTING or reg in popular or h in popular:
            black_url.add(r['url'])
        elif not official(h):
            black_dom.add(h)

    def system(url, p, thr):
        full = 'http://' + url
        h = host_of(full)
        if official(h):
            return 'safe', 'whitelist'
        if url in black_url or h in black_dom or registered_domain(h) in black_dom:
            return 'danger', 'blacklist'
        reasons = rules.find_reasons(full, 0)
        score, src = calibrate(float(p), thr), 'ai'
        floor = rule_floor(reasons)
        if floor > score:
            score, src = floor, 'rules'
        if registered_domain(h) in popular and score > CAUTION_MAX:
            score, src = CAUTION_MAX, src + '+popular_cap'
        return grade(score), src

    def evaluate(thr):
        res = [system(r['url'], p, thr) for r, p in zip(test, pt)]
        ph = [(v, s) for (v, s), y in zip(res, yt) if y == 1]
        no = [(v, s) for (v, s), y in zip(res, yt) if y == 0]
        warn = lambda v: v in ('caution', 'danger')  # 바로 열리지 않음
        return {
            'threshold': thr,
            'recall_warn': sum(warn(v) for v, _ in ph) / len(ph),          # 주의·위험(바로 안 열림)
            'recall_danger': sum(v == 'danger' for v, _ in ph) / len(ph),  # 위험 경고
            'fpr_warn': sum(warn(v) for v, _ in no) / len(no),
            'fpr_danger': sum(v == 'danger' for v, _ in no) / len(no),
            'caught_by': dict(Counter(s for v, s in ph if warn(v))),
            'missed_by': dict(Counter(s for v, s in ph if not warn(v))),
            'n_phish': len(ph), 'n_normal': len(no),
        }, res

    sys_cur, res_cur = evaluate(0.05)
    out['system_current'] = sys_cur
    if picks.get('val_fpr<=0.03'):
        out['system_tuned'], _ = evaluate(picks['val_fpr<=0.03']['threshold'])
    out['ai_only_test_current'] = ai_only(pt, yt, 0.05)
    out['blacklist_pre_test'] = {'domains': len(black_dom), 'urls': len(black_url)}

    # ---- 3) 놓친 피싱 분석(현재 기준) ----
    missed = [r['url'] for (v, _), r, y in zip(res_cur, test, yt) if y == 1 and v not in ('caution', 'danger')]
    regs = Counter(registered_domain(host_of('http://' + u)) for u in missed)
    tlds = Counter(host_of('http://' + u).rsplit('.', 1)[-1] for u in missed)
    shared = sum(1 for u in missed if registered_domain(host_of('http://' + u)) in SHARED_HOSTING)
    out['missed'] = {'n': len(missed), 'shared_hosting': shared,
                     'top_domains': regs.most_common(15), 'top_tlds': tlds.most_common(10),
                     'with_path_ratio': sum('/' in u for u in missed) / max(1, len(missed))}

    (ROOT / 'out' / 'system_eval.json').write_text(json.dumps(out, indent=2, ensure_ascii=False), encoding='utf-8')
    print(json.dumps({k: out[k] for k in ('threshold_picks', 'system_current', 'system_tuned', 'ai_only_test_current', 'blacklist_pre_test')},
                     indent=1, ensure_ascii=False, default=str))
    print('놓친 피싱:', out['missed']['n'], '· 무료 호스팅', shared)


if __name__ == '__main__':
    main()
