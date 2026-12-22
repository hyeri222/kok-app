"""검증·시험 CSV의 AI 확률을 한 번 계산해 저장한다(기준점 조정·서비스 전체 평가에 재사용).
실행: python score_splits.py out/model_v2 data/v2/val.csv data/v2/test.csv
결과: out/probs_<csv이름>.npy (CSV 줄 순서와 같음)"""
import csv
import sys
import time
from pathlib import Path

import numpy as np
import torch
from transformers import CanineForSequenceClassification, CanineTokenizer

MAX_CHARS = 256


def main(model_dir, *csv_paths):
    torch.set_num_threads(max(1, (torch.get_num_threads() or 4)))
    tok = CanineTokenizer.from_pretrained(model_dir)
    model = CanineForSequenceClassification.from_pretrained(model_dir).eval()
    for path in csv_paths:
        out = Path('out') / f'probs_{Path(path).stem}.npy'
        if out.exists():
            print('이미 있음:', out)
            continue
        rows = list(csv.DictReader(open(path, encoding='utf-8')))
        probs, t0 = [], time.time()
        for i in range(0, len(rows), 64):
            b = rows[i:i + 64]
            enc = tok([r['url'][:MAX_CHARS] for r in b], truncation=True, max_length=MAX_CHARS + 2,
                      padding=True, return_tensors='pt')
            with torch.inference_mode():
                probs += torch.softmax(model(**enc).logits, -1)[:, 1].tolist()
            if i % 3200 == 0:
                print(path, len(probs), '/', len(rows), round(time.time() - t0), 's', flush=True)
        np.save(out, np.array(probs, dtype=np.float32))
        print('저장:', out, round(time.time() - t0), 's')


if __name__ == '__main__':
    main(*sys.argv[1:])
