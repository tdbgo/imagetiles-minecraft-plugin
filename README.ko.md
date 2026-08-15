# ImageTiles

[English](README.md) · **한국어**

ImageTiles는 PNG 또는 JPEG 이미지를 마인크래프트 안의 타일형 지도 디스플레이로 만들어 줍니다. 이 디스플레이는 오직 패킷으로만 존재합니다. 충분히 가까이 다가온 플레이어에게 가짜 아이템 액자와 지도 픽셀 패킷을 보낼 뿐, 월드에는 아무것도 기록하지 않습니다. ImageTiles는 영구적인 Bukkit 아이템 액자 엔티티를 생성하지 않으며, ImageTiles의 어떤 경로로도 마인크래프트 월드 지도 저장 데이터가 만들어지지 않습니다.

그 결과 사진 벽면이 더 이상 엔티티 관리 문제가 아니게 됩니다. 눈덩이로 떨어뜨릴 액자도 없고, 틱을 소모할 엔티티도, 불러올 청크 기록도 없으며, 플러그인을 제거해도 월드에 남는 것이 없습니다. 배치 정보는 `plugins/ImageTiles` 아래 ImageTiles 자체 파일에만 저장됩니다. 디스플레이가 패킷으로 그려지기 때문에 배치 제거도 명령어 한 번이면 끝나고 잔여물이 남지 않습니다.

플레이어에게는 클라이언트 모드, 리소스 팩, 프록시 플러그인이 전혀 필요하지 않습니다. 원본은 폴더에 넣어 둔 로컬 파일일 수도 있고, ImageTiles가 **단 한 번만** 내려받아 로컬 사본으로 보관하는 HTTPS URL일 수도 있습니다. 따라서 재시작이나 캐시 재생성 시 다시 네트워크로 나가지 않습니다.

버전마다 달라지는 패킷 처리는 필수 의존성인 [BKCommonLib](https://www.spigotmc.org/resources/bkcommonlib.39590/)에 위임합니다. ImageTiles 자체는 CraftBukkit이나 NMS 패키지를 직접 참조하지 않습니다.

## 요구 사항

| 항목 | 요구 사항 |
|---|---|
| 서버 | Spigot·Paper 등의 Bukkit 호환 서버 |
| 마인크래프트 | 1.12.2 ~ 26.2 ([docs/COMPATIBILITY.md](docs/COMPATIBILITY.md) 참고) |
| Java | 서버가 요구하는 버전. ImageTiles 자체는 Java 8 바이트코드로 배포됩니다 |
| 필수 플러그인 | 선택한 서버와 호환되는 BKCommonLib 빌드. 컴파일·검증 기준은 2.0.2 |
| 클라이언트 | 바닐라. 모드·리소스 팩·설치 불필요 |

플러그인은 `org.xerial:sqlite-jdbc:3.50.3.0`을 런타임 라이브러리로 선언합니다. 이는 아래에 설명된 선택적 1회성 마이그레이션에서 레거시 CustomImages SQLite 파일을 읽을 때만 사용됩니다. ImageTiles는 원격 데이터베이스에 접속하지 않으며, 자체 저장소로 SQLite를 쓰지도 않습니다. `plugin.yml` 라이브러리를 지원하는 서버는 ImageTiles 최초 시작 시 이 의존성을 Maven Central에서 내려받을 수 있으며, SQLite JDBC는 ImageTiles JAR 안에 포함되지 않습니다.

## 설치

1. 사용 중인 마인크래프트 서버에 맞는 BKCommonLib 빌드를 설치하고 정상적으로 활성화되는지 확인합니다.
2. `./gradlew build`(Windows는 `gradlew.bat build`)로 ImageTiles를 빌드하고 `build/libs/ImageTiles-0.3.0-SNAPSHOT.jar`을 `plugins/`에 넣습니다. 아직 공개된 바이너리 릴리스는 없습니다.
3. 서버를 한 번 시작합니다. `plugins/ImageTiles`에 `config.yml`, `lang/` 번들, 데이터 디렉터리가 생성됩니다.
4. 서버를 종료하고 `config.yml`을 검토한 뒤 다시 시작합니다. 설정은 플러그인 활성화 시점에 읽힙니다.

## 5분 빠른 시작

```text
1. picture.png 를 plugins/ImageTiles/images 에 넣습니다
2. /image create lobby-banner picture.png --size 6x3 --fit contain
3. /image list          (상태가 준비됨/ready가 될 때까지 기다립니다)
4. /image place lobby-banner 5
5. 앞쪽 벽면을 바라봅니다
```

`--size 6x3`은 가로 6타일, 세로 3타일을 뜻합니다. 1타일은 128×128 지도 픽셀이므로 이 디스플레이는 768×384 지도 픽셀입니다. 제거하려면 `/image placements`로 짧은 ID를 확인한 뒤 `/image unplace <ID>`를 실행합니다.

## 이미지: 입력, 생성, 배치, 제거

### 이미지 넣기

**로컬 파일.** `.png`, `.jpg`, `.jpeg` 파일을 `plugins/ImageTiles/images`에 넣습니다. 최종 경로가 해당 디렉터리 안에 머무는 한 하위 폴더도 사용할 수 있습니다. **공백이 포함된 파일명도 그대로 입력할 수 있습니다.** ImageTiles가 인자 토큰을 다시 이어 붙입니다.

```text
/image create city-logo city logo.png --size 3x2
```

파일 확장자와 실제 디코딩 형식이 일치해야 합니다. JPEG 바이트를 담은 `.png` 파일은 거부됩니다.

**URL 가져오기.** 파일명 대신 `http(s)://` URL을 넘깁니다. 이 경우 별도의 `imagetiles.create.url` 권한이 필요합니다.

```text
/image create transit-map https://example.org/transit.png --size 12x8
```

URL은 `plugins/ImageTiles/imports`로 **한 번만** 내려받고, 이후에는 로컬 사본을 사용합니다. 재시작, 캐시 재생성, 재렌더링 모두 원본 서버에 다시 접속하지 않습니다. 기본값은 HTTPS이며 일반 HTTP는 명시적으로 허용해야 합니다(`imports.allow-http`). 최초 요청과 모든 리다이렉트마다 목적지를 다시 해석하여 루프백·사설·링크 로컬 등 예약된 주소 대역을 거부하고, 리다이렉트 횟수·URL 길이·연결 시간·읽기 시간·전체 시간·수신 바이트를 모두 제한합니다. 서명된 URL에는 자격 증명이 담길 수 있으므로 쿼리 문자열은 기록·출력·저장되지 않으며, 저장되는 메타데이터에는 스킴·호스트·포트·경로와 `[query hidden]` 표시만 남습니다.

### 크기와 맞춤 방식

`--size`를 생략하거나 `--size auto`를 쓰면 설정된 한도 안에서 원본의 자연스러운 타일 해상도를 유지합니다. `--size WIDTHxHEIGHT`를 쓰면 격자 크기를 직접 지정합니다.

`--fit`은 원본을 격자에 어떻게 넣을지 결정합니다.

| 모드 | 동작 |
|---|---|
| `contain` | 비율을 유지한 채 이미지 전체를 격자 안에 넣습니다 (기본값) |
| `cover` | 비율을 유지한 채 격자를 채우고 넘치는 부분은 잘라냅니다 |
| `stretch` | 비율을 무시하고 격자에 정확히 맞춥니다 |

디코딩, 크기 조정, 팔레트 변환, 저장은 모두 서버 스레드 밖에서 수행됩니다. 명령어는 즉시 반환되고, 이미지가 준비되면 알려 줍니다.

### 배치와 제거

```text
/image place <name> [distance] [auto|north|south|east|west|up|down]
```

`auto`는 바라보는 방향에서 가장 가까운 정방향으로 스냅하고 시야 정면에 중앙 정렬합니다. `up`은 바닥에, `down`은 천장에 배치하며 **둘 다 마인크래프트 1.13 이상이 필요합니다.** 1.12에서는 안내 메시지와 함께 거부됩니다. 거리는 `display.default-placement-distance`가 기본값이고 `display.max-placement-distance`로 제한됩니다.

배치는 월드, 기준 좌표, 방향, 회전, 이미지 참조만 저장합니다. 뒷받침하는 블록이나 실제 액자, 월드 변경은 필요 없습니다. `/image placements`로 저장된 배치와 짧은 ID를 확인하고 `/image unplace <ID>`로 하나를 제거합니다. `/image delete <name>`은 이미지 정의를 제거하며, 해당 이미지를 사용하는 배치가 남아 있으면 거부됩니다.

픽셀은 한꺼번에 쏟아붓지 않고 플레이어별로 분산 전송됩니다. 기본값 `display.map-packets-per-tick: 64`는 플레이어당 틱마다 약 1 MiB의 원본 팔레트 바이트에 해당하므로, 256타일 벽면은 약 4틱 만에 완성됩니다. 누락은 없습니다. 실패한 패킷은 큐 맨 앞에 남아 재시도되고, `-1`로 설정하면 무제한 전송으로 되돌아갑니다.

## 명령어와 권한

기본 명령어는 `/image`, 별칭은 `/imagetiles`와 `/itiles`입니다.

| 명령어 | 용도 | 권한 |
|---|---|---|
| `/image` 또는 `/image help` | 명령어 목록 표시 | `imagetiles.use` |
| `/image create <name> <file or URL> [--size auto\|WIDTHxHEIGHT] [--fit contain\|cover\|stretch]` | 이미지 생성 (플레이어 전용) | `imagetiles.create`, URL은 추가로 `imagetiles.create.url` |
| `/image list` | 등록된 이미지와 준비/로딩 상태 표시 | `imagetiles.use` |
| `/image info <name>` | 격자, 픽셀 크기, 원본, 맞춤 방식, 생성자 표시 | `imagetiles.use` |
| `/image place <name> [distance] [auto\|north\|south\|east\|west\|up\|down]` | 가상 디스플레이 배치 (플레이어 전용) | `imagetiles.place` |
| `/image placements` | 저장된 배치와 짧은 ID 목록 | `imagetiles.place` |
| `/image unplace <ID>` | 배치 하나 제거 | `imagetiles.unplace` |
| `/image delete <name>` | 이미지 정의 제거 | `imagetiles.delete` |
| `/image give <name>` | 가상 전용 정책 안내 출력 | `imagetiles.give` |
| `/image language` | 감지된 메시지 언어와 사용 가능한 언어 표시 | `imagetiles.use` |

`imagetiles.use`의 기본값은 **true**이고, 나머지 모든 노드는 **op**입니다. `imagetiles.admin`은 위 권한을 모두 포함하는 상위 노드입니다.

`/image give`는 실제 지도 아이템을 만들거나 지급하지 않습니다. `give` 명령이 있던 플러그인에서 옮겨 온 운영자가 알 수 없는 명령어 오류 대신 설명을 받도록 남겨 둔 것입니다.

이미지 이름에는 문자, 숫자, 점, 밑줄, 하이픈을 1~64자 사용할 수 있습니다. 예전 `--width` / `--height` 옵션 쌍은 명령어 호환을 위해 계속 해석되지만 도움말과 탭 완성에서는 의도적으로 제외했습니다. `--size`를 사용하세요.

## 설정, 저장소, 네트워크 동작

`config.yml`의 섹션과 배포 기본값입니다.

**`language`** — `default: ko_KR`, `fallback: en_US`, `use-player-locale: true`. 한국어와 영어 번들이 기본 포함되며, `lang/<locale>.yml` 파일을 추가하면 자동으로 인식됩니다. 업그레이드 시 사용자가 수정한 언어 파일은 덮어쓰지 않고, 새로 추가된 핵심 메시지는 기본 번들 번역으로 대체됩니다.

**`generation`** — `default-fit: contain`, `max-file-size-mib: 64`, `max-source-pixels: 64000000`, `max-columns: 32`, `max-rows: 32`, `max-tiles: 256`, `worker-queue-size: 4`. 넉넉하게 잡은 안전장치일 뿐 **무제한이 아닙니다.** 64 MiB를 넘는 파일, 6,400만 픽셀을 넘는 원본, 32×32 또는 총 256타일을 넘는 격자는 한도를 올리기 전까지 거부됩니다. 격자 한도는 `config.yml`에서 구현 상한인 1024까지 올릴 수 있으며, `max-columns × max-rows`가 더 작으면 `max-tiles`는 자동으로 그 값으로 낮춰집니다.

**`imports`** — `enabled: true`, `allow-http: false`, `max-redirects: 3`, `connect-timeout-ms: 5000`, `read-timeout-ms: 15000`, `total-timeout-ms: 30000`, `max-url-length: 2048`.

**`display`** — `default-placement-distance: 4`, `max-placement-distance: 32`, `show-distance: 64`, `hide-distance: 80`, `refresh-interval-ticks: 10`, `map-packets-per-tick: 64`. 표시 거리와 숨김 거리를 분리해 경계에서의 깜빡임을 방지합니다.

**`migration.custom-images`** — `mode: off`, `database: ../Images/images.db`. 다음 절을 참고하세요. 데이터베이스 경로는 임의의 파일시스템 위치가 아니라 서버의 `plugins` 디렉터리 안에서 해석됩니다.

### 디스크에 저장되는 것

ImageTiles가 저장하는 모든 것은 `plugins/ImageTiles` 아래에 있습니다.

| 경로 | 내용 |
|---|---|
| `images/` | 운영자 소유의 PNG/JPEG 원본 파일 |
| `imports/` | 콘텐츠 해시로 이름 붙은 1회성 URL 다운로드 (플러그인 소유) |
| `cache/*.tiles` | 압축·체크섬·콘텐츠 주소화된 렌더링 픽셀 |
| `data.yml` | 이미지 메타데이터와 가상 지도 ID — 픽셀 데이터는 저장하지 않음 |
| `placements.yml` | 배치 메타데이터 |
| `config.yml`, `lang/` | 설정과 메시지 번들 |
| `customimages-migration.yml` | 마이그레이션을 실행한 경우에만 기록되는 완료 표식 |

ImageTiles는 `.dat` 파일을 만들지 않습니다. `world/data/map_*.dat`도, `idcounts.dat`도, 청크나 엔티티 기록도 없습니다. 지도 생성·렌더러·지도 아이템 API가 프로덕션 소스에 다시 들어오면 빌드 게이트가 빌드를 실패시킵니다. 예전 플러그인이 남긴 파일은 ImageTiles 저장소로 읽지도 않고 자동으로 삭제하지도 않습니다.

렌더링 결과가 바이트 단위로 동일하면 이미지 이름이나 원본 인코딩이 달라도 한 번만 저장되고, 동일한 다운로드는 하나의 파일을 공유합니다. 파생 캐시와 가져온 파일은 커밋된 기록과 진행 중인 생성 작업 어느 쪽도 참조하지 않을 때에만 정리됩니다. 로컬 원본 파일은 ImageTiles가 삭제하지 않습니다. `/image delete`는 정의를 지울 뿐 파일은 건드리지 않습니다.

따라서 플러그인 폴더 전체 크기는 원본 파일 + 압축된 파생 캐시 + 소량의 메타데이터입니다. 형식 세부 사항과 읽기 전용 코퍼스 측정치는 [docs/STORAGE.md](docs/STORAGE.md)를 참고하세요.

### 네트워크 동작

ImageTiles 코드가 직접 시작하는 외부 네트워크 활동은 `/image create <name> <URL>`로 요청한 1회성 URL 가져오기뿐입니다. 텔레메트리, 업데이트, 라이선스 서버에는 접속하지 않으며, `imports.enabled: false`로 이 기능을 끌 수 있습니다. 별도로 호환 서버는 최초 시작 시 선언된 SQLite JDBC 라이브러리를 Maven Central에서 해석할 수 있습니다. 이는 ImageTiles 가져오기 기능이 아니라 서버의 의존성 해석 동작입니다.

## 업그레이드와 마이그레이션

**ImageTiles 업그레이드.** JAR을 교체하고 재시작하면 됩니다. 데이터 파일에는 스키마 버전이 있어 자리에서 업그레이드됩니다. 이전 기록은 하위 호환 기본값으로 읽히고, 물리적 지도 ID가 담긴 레거시 기록은 서비스 시작 전에 가상 ID로 재할당되어 원자적으로 다시 기록되며, 버전 1 원시 캐시는 압축 형식으로 다시 작성됩니다. 사용자가 수정한 `config.yml`과 언어 파일은 유지됩니다.

**Images / CustomImages 2.5.x에서 이전.** ImageTiles는 레거시 `images.db`를 한 번 가져올 수 있습니다. `migration.custom-images.mode`를 설정합니다.

- `off` (기본값) — 아무 동작도 하지 않으며 데이터베이스를 열지 않습니다.
- `dry-run` — 직렬화된 모든 행을 읽고 검증한 뒤 개수와 원본 해시를 로그에 기록하며, ImageTiles 데이터는 변경하지 않습니다.
- `apply` — 가져온 이미지와 배치를 실제로 기록합니다.

설정된 데이터베이스 경로는 `plugins` 디렉터리 안으로 해석되어야 합니다. `apply`는 ImageTiles에 기존 이미지와 배치가 하나도 없을 때에만 허용되고, 원본 데이터베이스는 읽기만 할 뿐 수정하지 않으며, 같은 원본을 두 번 가져오지 않도록 완료 표식을 남깁니다. 레거시 행은 자체 렌더링 타일을 갖고 있으므로 원본 이미지 파일이 없어도 디스플레이를 복원할 수 있습니다. 가져온 기록은 레거시 원본으로 표시되고 `stretch` 맞춤이 적용됩니다. 먼저 `dry-run`을 실행하고, `apply` 전에 두 플러그인 폴더를 모두 백업하세요.

## 제한 사항

- **1.12~1.15에서 액자 테두리.** ImageTiles는 마인크래프트 1.16 이상 패킷 경로에서만 투명 액자 메타데이터를 적용합니다. 1.12~1.15 바닐라 클라이언트에서는 패킷으로만 존재하는 액자 테두리가 이미지 주위에 보일 수 있습니다. 서버에 실제 엔티티가 없다는 점은 그대로입니다.
- **바닥/천장 배치는 1.13 이상 필요.** 1.12에서는 `up`과 `down`이 거부됩니다.
- **SQLite 자동 의존성 해석은 비교적 최신 서버 기능입니다.** 일반 이미지 표시는 SQLite를 사용하지 않지만 선택적 레거시 DB 마이그레이션에는 SQLite JDBC가 필요합니다. `plugin.yml` 라이브러리를 지원하기 이전 서버는 이를 자동으로 내려받지 않으므로, 선언형 라이브러리를 지원하는 호환 서버에서 마이그레이션을 수행하세요.
- **PNG와 JPEG만 지원.** GIF, WebP, 애니메이션, 동영상은 지원하지 않습니다.
- **기본값에는 한도가 있습니다.** 기본 상태에서 64 MiB, 원본 6,400만 픽셀, 32열, 32행, 이미지당 256타일이며 격자 한도의 구현 상한은 1024입니다.
- **표시 전용.** 이미지는 상호작용하지 않습니다. 클릭 처리, 커서, 지도 마커가 없습니다.
- **테스트 근거가 전체 시각 검증은 아닙니다.** 컴파일 게이트와 클라이언트 없는 테스트는 [docs/TESTING.md](docs/TESTING.md)에 정리되어 있으며, 지원하는 모든 버전에서 실제 클라이언트로 시각 확인을 수행하지는 않았습니다.

## 문제 해결

**플러그인이 활성화되지 않음.** BKCommonLib이 먼저 로드되었는지 확인하세요. 허용 범위를 벗어난 설정값이 있어도 명시적인 로그 메시지와 함께 비활성화됩니다.

**레거시 마이그레이션에서 SQLite 드라이버가 없다고 표시됨.** 서버가 선언된 SQLite JDBC 라이브러리를 해석하지 못한 상태입니다. 오래된 서버 로더에서 주로 발생하므로, 선언형 라이브러리를 지원하는 호환 서버에서 1회성 마이그레이션을 실행하세요.

**`No image named ... exists`.** 이름은 등록된 이미지와 대소문자 구분 없이 비교됩니다. `/image list`로 확인하세요.

**`... is still loading`.** 생성은 비동기입니다. `/image list`가 `ready`를 표시할 때까지 기다리세요.

**로컬 파일 생성 실패.** 파일이 `plugins/ImageTiles/images`에 있는지, 확장자가 실제 내용과 일치하는 `.png`/`.jpg`/`.jpeg`인지, 파일 크기와 픽셀 한도 안에 있는지 확인하세요.

**URL 가져오기 실패.** `imports.enabled` 여부, `imagetiles.create.url` 권한 보유 여부, URL이 HTTPS인지(또는 `allow-http`가 켜져 있는지), 호스트가 공용 주소인지 확인하세요. 사설·루프백 대상은 설계상 거부됩니다. 시간 제한과 바이트 한도는 `config.yml`에 있습니다.

**`The requested tile dimensions exceed the configured limits`.** `--size`를 줄이거나 `generation` 한도를 올리세요.

**`Floor and ceiling images require Minecraft 1.13 or newer`.** 1.12에서는 정방향을 사용하세요.

**이미지는 나오는데 액자 테두리가 보임.** 1.12~1.15 클라이언트에서는 정상입니다. 제한 사항을 참고하세요.

**큰 벽면이 서서히 채워짐.** 플레이어별 분산 전송 때문입니다. `display.map-packets-per-tick`을 올리거나 `-1`로 설정해 무제한 전송을 사용하세요.

## 지원과 라이선스

ImageTiles by PLAYCITY BLOCK.

ImageTiles는 [MIT License](LICENSE)로 배포됩니다. 포함되거나 참조되는 제3자 구성요소는 [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)에 정리되어 있습니다.

소스와 이슈 추적은 [GitHub](https://github.com/tdbgo/imagetiles-minecraft-plugin)에서 제공합니다. 재현 가능한 버그와 호환성 보고는 [GitHub Issues](https://github.com/tdbgo/imagetiles-minecraft-plugin/issues)를 사용하세요. 아직 공개된 바이너리 릴리스나 별도 지원 채널은 없습니다. 다음 명령으로 소스에서 빌드할 수 있습니다.

```powershell
.\gradlew.bat clean build --console=plain
```

JAR은 `build/libs`에 생성됩니다. `check`는 Java 8 바이트코드를 검증하고, 물리적 지도 생성·렌더링 API를 거부하며, 설정된 모든 호환성 API에 대해 프로덕션 소스를 다시 컴파일하고, JAR의 라이선스 고지와 외부 의존성 경계를 검사합니다.

추가 문서: [docs/COMPATIBILITY.md](docs/COMPATIBILITY.md) · [docs/STORAGE.md](docs/STORAGE.md) · [docs/TESTING.md](docs/TESTING.md)
