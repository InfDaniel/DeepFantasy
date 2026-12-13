<p align="center"><img src="../docs/assets/icon.png" width="80" alt="DeepFantasy" /></p>
<h1 align="center">DeepFantasy</h1>
<p align="center"><strong>세계를 만들고, 그 안의 인물이 되어, 다음 이야기를 발견하세요.</strong></p>

<p align="center"><a href="../README.md">English</a> · <a href="README.zh-CN.md">简体中文</a> · <a href="README.zh-TW.md">繁體中文</a> · <a href="README.ja-JP.md">日本語</a> · <a href="README.ko-KR.md">한국어</a> · <a href="README.es-ES.md">Español</a> · <a href="README.tr-TR.md">Türkçe</a> · <a href="README.ru-RU.md">Русский</a> · <a href="README.fr-FR.md">Français</a> · <a href="README.de-DE.md">Deutsch</a></p>

<p align="center"><strong>0.0.1 · Windows x64 · Android 12+ · 10 languages</strong></p>

<p align="center"><strong><a href="../dist/DeepFantasy-0.0.1.msi?raw=true">Windows용 다운로드 (MSI)</a> · <a href="../dist/DeepFantasy-0.0.1-debug.apk?raw=true">Android 테스트 버전 (APK)</a></strong> · <a href="../dist/SHA256SUMS.txt">SHA-256</a></p>

<p align="center"><a href="../README.md#build-and-verify">소스에서 빌드</a> · <a href="../docs/KNOWN_ISSUES.md">알려진 문제</a></p>

<p align="center"><img src="../docs/assets/create.png" alt="DeepFantasy" width="800" /></p>


<p align="center">DeepFantasy는 Windows와 Android를 위한 AI 기반 상호작용 이야기 작업 공간입니다. 일상, 역사 모험, 미래 또는 나만의 세계를 탐험하세요. 세계는 공유하고 캐릭터는 각 플레이어가 따로 만듭니다.</p>

## 주요 기능

- 시작 화면의 네 가지 경로: AI 창작, TXT/Markdown 가져오기, 직접 쓰기, 저장한 세계 사용.
- 일상, 역사, 규칙, 집단의 이해관계와 행동 가능한 도입부를 갖춘 세계. 매번 새로운 영감을 뽑고 최근 세계와 초안의 중복 여부는 기기에서만 확인합니다.
- 이름, 과거, 현장에 온 이유와 성격을 편집할 수 있는 캐릭터. 직접 작성하거나 AI로 무작위 생성합니다.
- 혼자 또는 같은 로컬 네트워크에서 최대 네 명까지 플레이. 개인 시점을 유지하며 모두 캐릭터를 확정한 뒤 시작합니다.
- 과거 내용 스크롤, 집중 읽기, 글자 크기와 줄 간격, 서재 및 허용된 이야기 내보내기.

## 시작하기

1. 위 링크에서 Windows용 MSI 또는 Android 테스트용 APK를 다운로드하세요. SHA-256 값을 확인한 다음 파일을 열어 설치하세요.
2. 설정 → 모델 연결에서 제공업체, API 유형, URL과 모델 ID를 선택하세요. 필요한 키를 입력하고 검증하세요. 검증은 테스트 입력 하나를 전송합니다. JSON 출력과 다중 플레이어 충돌용 도구 호출이 필요합니다.
3. 새 이야기에서 언어, 세계 출처, 인원과 선택적 행동 시간을 정하세요.
4. 배경을 읽고 캐릭터를 직접 쓰거나 AI로 생성한 후 확정하세요. 같은 로컬 네트워크의 친구를 초대하고 모두 준비되면 호스트가 시작합니다.
5. 행동을 입력하거나 잠시 망설여 장면을 진행하세요. 나중에 서재에서 계속할 수 있습니다.

## 세계, 언어와 데이터


AI 창작과 이어 쓰기에는 연결된 모델이 필요합니다. 배포판에는 오프라인 샘플 응답 생성기가 없습니다. 처음 실행하면 네 단계 안내가 열립니다. 이야기 유형과 분위기를 선택할 수 있으며, 생성 후 제목과 배경, 도입부를 편집하거나 같은 설정으로 다시 생성할 수 있습니다.


한국어 세계 배경은 약 1400~2400자와 별도의 도입부를 요청합니다. 배경은 UTF-8 기준 12KB까지입니다. PDF/EPUB 가져오기는 아직 지원하지 않습니다. 목표는 플레이어가 결정합니다. 품질은 모델에 따라 다르며 실패를 미리 쓴 문장으로 대체하지 않습니다.


인터페이스와 이야기 언어는 독립적으로 설정합니다. 중국어 간체·번체, 영어, 일본어, 한국어, 스페인어, 튀르키예어, 러시아어, 프랑스어와 독일어를 지원합니다. 표시 언어를 바꿔도 기존 내용은 다시 번역하지 않습니다.


저장 데이터는 로컬에 있습니다. 클라우드 모델에는 필요한 세계, 캐릭터, 행동과 허용된 기록이 전달되며 참가자는 입장 전에 범위를 확인합니다. 자격 증명은 Windows DPAPI와 Android Keystore로 보호합니다. 기본 모델 변경은 새 이야기에 적용됩니다.


## 업데이트와 빌드


앱을 닫고 데이터 폴더를 보존한 뒤 새 MSI를 설치하세요. 마이그레이션은 기존 세계를 유지합니다. 이전 오프라인 샘플은 읽을 수 있지만 AI로 계속하려면 모델을 연결하고 저장한 세계에서 새 이야기를 시작하세요. 반복 문제 때문에 저장 데이터를 삭제할 필요는 없습니다.


JDK 21, MSI용 WiX 3, Android SDK Platform 35 및 Build Tools 35.0.0이 필요합니다. JAVA_HOME과 ANDROID_HOME을 설정하세요. .tools의 준비된 도구도 사용할 수 있습니다. 최초 의존성 확인에는 네트워크가 필요합니다. debug APK는 테스트용이며 release APK는 게시자의 서명이 필요합니다. MSI는 현재 Authenticode 서명이 없습니다.


## 개발 현황


개발이 계속되고 있습니다. 네트워크 검색, Android 백그라운드 호스팅, 호스트 교체, 중간 참가, AI 플레이어와 전체 복원은 추가 구현이 필요합니다. 장기 다국어 플레이와 서로 다른 기기의 조합에는 더 많은 테스트가 필요합니다. 기여와 번역 교정을 환영합니다.


```powershell
.\build.ps1
.\build.ps1 -DesktopOnly
.\verify-build.ps1 -LaunchDesktop
```

[README — build & architecture](../README.md#build-and-verify) · [CONTRIBUTING](../CONTRIBUTING.md) · [CHANGELOG](../CHANGELOG.md)

[World prompts](../domain/src/main/kotlin/story/domain/RandomStories.kt) · [Localized prompts](../domain/src/main/resources/prompts) · [Interface catalogs](../domain/src/main/resources/i18n)
