# Discord Bridge

마인크래프트 서버와 디스코드 봇([Choibot](https://github.com/jwchoi0307/Choibot))을 WebSocket으로 잇는 **서버 전용** 모드입니다.

- **이 브랜치: Minecraft 1.21.1 / NeoForge 21.1.x / Java 21**
- 외부 라이브러리 없음 (Java 기본 WebSocket + 마인크래프트에 포함된 Gson)
- 플레이어는 설치할 필요가 없습니다. 실수로 클라이언트에 들어가도 아무 동작을 하지 않습니다.

## 버전별 브랜치

| 브랜치 | Minecraft | 로더 | 모드 버전 | 상태 |
|---|---|---|---|---|
| `neoforge-1.21.1` | 1.21.1 | NeoForge | 2.x | 현재 버전 (1.20.1판을 포팅하고 수정) |
| `forge-1.20.1` | 1.20.1 | Forge | 1.x | 예전 버전 |

## 설치

1. `discordbridge-neoforge-1.21.1-<버전>.jar` 를 서버의 `mods/` 에 넣습니다. (모드팩 저장소에서는 `server-overrides/mods/`)
2. 서버를 한 번 켜면 `config/discordbridge-common.toml` 이 생깁니다.
3. 봇 주소를 적고 서버를 재시작합니다.

```toml
[general]
websocket_uri = "ws://192.168.0.10:8080"
auth_token = ""
```

| 항목 | 설명 |
|---|---|
| `websocket_uri` | 봇 주소. 비워 두면 꺼짐. 같은 컴퓨터면 `ws://127.0.0.1:포트`, 같은 공유기면 `ws://봇IP:포트`, 외부 봇은 `wss://` |
| `auth_token` | (선택) 봇에 `Authorization: Bearer <토큰>` 헤더로 보냄. 봇이 검사해야 효과가 있음 |

`server-overrides/` 는 공개로 올라가므로 이 설정 파일은 거기에 넣지 말고 **서버에서 직접** 고치세요.

## 동작

- 서버가 완전히 켜진 뒤 연결하고, 퇴장 알림까지 모두 보낸 뒤 끊습니다.
- 연결이 끊기면 5초~60초 간격으로 다시 연결합니다. 응답 없는 연결은 20초마다 핑으로 확인해 약 90초 안에 정리합니다.
- 끊겨 있는 동안의 채팅은 보내지 않습니다. (나중에 몰아서 올라가지 않도록)
- 다른 모드가 취소한 채팅·사망은 보내지 않습니다. 가짜 플레이어(FakePlayer)도 제외합니다.
- `showDeathMessages` 게임룰이 꺼져 있으면 사망을 보내지 않습니다.
- 게임 채팅의 `@everyone`, `@here`, `<@...>` 는 디스코드에서 알림이 가지 않게 바꿉니다.
- 디스코드 채팅은 `§` 를 없애고 한 줄, 최대 500자로 줄입니다. 글자가 없는 메시지(사진만)는 표시하지 않습니다.

## 메시지 형식 (JSON)

모드 → 봇

| type | 필드 |
|---|---|
| `join`, `leave` | `player`, `uuid` |
| `chat`, `death` | `player`, `uuid`, `message` |
| `list_response` | `request_id`, `count`, `max`, `players` |
| `tps_response` | `request_id`, `tps`, `mspt`, `dimensions` |

`dimensions` 의 첫 항목 `전체` 가 실제 TPS입니다. 나머지는 `/neoforge tps` 와 같은 차원별 값이고, 디스코드 임베드 제한(25칸) 때문에 느린 순서로 24개까지만 보냅니다.

봇 → 모드

| type | 필드 |
|---|---|
| `discord_chat` | `author`, `message` |
| `get_list`, `get_tps` | `request_id` |

## 빌드

```powershell
.\gradlew.bat build
```

결과: `build/libs/discordbridge-neoforge-1.21.1-<버전>.jar`
