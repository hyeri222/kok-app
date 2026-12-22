# KoK

문자 속 링크를 누르면 열기 전에 먼저 검사하는 안드로이드 앱입니다.
인공지능서비스개발II 팀 프로젝트로 만들었습니다.

![검사 화면](screenshots/검사화면_수정후.png)

## 동작 방식

KoK을 기본 브라우저로 설정하면 문자에서 누른 링크를 KoK이 먼저 받습니다.

1. 은행, 택배, 공공기관 같은 공식 주소는 휴대폰에서 확인하고 바로 엽니다.
2. 나머지는 서버에서 피싱 목록과 대조합니다.
3. 단축 URL은 실제 목적지를 찾아서 검사합니다.
4. 목록에 없는 주소는 CANINE 모델로 위험 점수를 매깁니다.

| 결과 | 점수 | 처리 |
|---|---|---|
| 안전 | 0~39 | 원래 쓰던 브라우저로 열기 |
| 주의 | 40~69 | 이유를 보여 주고 열지 묻기 |
| 위험 | 70~100 | 경고 화면 |
| 확인 못 함 | - | 열지 않음 |

카카오톡처럼 앱 안에서 링크를 여는 경우는 검사하지 못합니다.

## 모델 성능

`google/canine-s`를 URL 17만 개로 미세조정했습니다. 2025년 12월까지의 주소로 학습하고 2026년 5~10월 주소 26,868개로 시험했습니다.

| 정확도 | 정밀도 | 재현율 | 오탐률 |
|---|---|---|---|
| 89.8% | 98.4% | 81.0% | 1.3% |

시험에 쓴 피싱 주소는 대부분 해외 주소라, 최신 국내 스미싱에 대한 성능은 따로 확인하지 못했습니다.

모델: https://huggingface.co/6hzl/kok-canine

## 폴더

- `android/` 앱 (Kotlin, Android 10 이상)
- `server/` 검사 서버 (FastAPI)
- `training/` 데이터 정리, 학습, 평가
- `docs/` 기획서

## 실행

서버 (Windows PowerShell)

```powershell
cd server
python -m venv .venv
.venv\Scripts\pip install -r requirements.txt
$env:MODEL_ID = "6hzl/kok-canine"
.venv\Scripts\python -m uvicorn app.main:app --port 8000
```

앱 (에뮬레이터나 USB로 연결한 휴대폰)

```powershell
cd android
.\gradlew installDebug
adb reverse tcp:8000 tcp:8000
```

## 데이터 출처

- 피싱: 한국인터넷진흥원 피싱사이트 URL(공공데이터포털), PhishTank
- 정상: Tranco, Common Crawl, 한국어 위키백과 외부 링크

글꼴은 Pretendard(SIL OFL 1.1), 아이콘은 Lucide(ISC)를 사용했습니다.
