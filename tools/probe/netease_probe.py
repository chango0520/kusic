#!/usr/bin/env python3
"""网易云音乐 weapi 接口可用性探测（匿名，2026-12）

不依赖第三方 HTTP 库，加密用 cryptography。
仅供接口现状确认，输出会落盘到 probe_result.json。
"""
import base64
import gzip
import hashlib
import json
import os
import random
import sys
import time
import urllib.error
import urllib.parse
import urllib.request

from cryptography.hazmat.primitives import padding
from cryptography.hazmat.primitives.ciphers import Cipher, algorithms, modes
from cryptography.hazmat.primitives.serialization import load_der_public_key

BASE_URL = "https://music.163.com"
IV = b"0102030405060708"
PRESET_KEY = b"0CoJUm6Qyw8W8jud"
EAPI_KEY = b"e82ckenh8dichen8"
BASE62 = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789"
# 2026-12 当前公钥（来源：@neteasecloudmusicapienhanced/api 4.42.0 util/crypto.js）
PUBKEY_B64 = "MIGfMA0GCSqGSIb3DQEBAQUAA4GNADCBiQKBgQDgtQn2JZ34ZC28NWYpAUd98iZ37BUrX/aKzmFbt7clFSs6sXqHauqKWqdtLkF2KexO40H1YTX8z2lSgBBOAxLsvaklV8k4cBFK9snQXE9/DDaFt6Rr7iVZMldczhC0JNgTz+SHXT6CBHuX3e9SdB1Ua44oncaTWz7OBGLbCiK45wIDAQAB"
_pub = load_der_public_key(base64.b64decode(PUBKEY_B64))
MODULUS, EXPONENT = _pub.public_numbers().n, _pub.public_numbers().e

UA = (
    "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 "
    "(KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36 Edg/124.0.0.0"
)
DEFAULT_COOKIE = "os=pc; appver=3.1.17.204416; channel=netease"

RESULTS = []


def _aes(data: bytes, key: bytes, mode: str, out: str) -> str:
    padder = padding.PKCS7(128).padder()
    padded = padder.update(data) + padder.finalize()
    cipher = Cipher(
        algorithms.AES(key),
        modes.CBC(IV) if mode == "cbc" else modes.ECB(),
    )
    enc = cipher.encryptor()
    ct = enc.update(padded) + enc.finalize()
    if out == "hex":
        return ct.hex().upper()
    return base64.b64encode(ct).decode()


def encrypt_weapi(payload: dict) -> dict:
    payload = dict(payload)
    payload.setdefault("csrf_token", "")
    text = json.dumps(payload, ensure_ascii=False, separators=(",", ":"))
    secret = "".join(random.choice(BASE62) for _ in range(16))
    first = _aes(text.encode("utf-8"), PRESET_KEY, "cbc", "b64")
    params = _aes(first.encode("utf-8"), secret.encode("utf-8"), "cbc", "b64")
    m = int.from_bytes(secret[::-1].encode("utf-8"), "big")
    enc_sec_key = pow(m, EXPONENT, MODULUS).to_bytes(128, "big").hex()
    return {"params": params, "encSecKey": enc_sec_key}


def encrypt_eapi(api_path: str, payload: dict) -> dict:
    text = json.dumps(payload, ensure_ascii=False, separators=(",", ":"))
    msg = f"nobody{api_path}use{text}md5forencrypt"
    digest = hashlib.md5(msg.encode("utf-8")).hexdigest()
    data = f"{api_path}-36cd479b6b5-{text}-36cd479b6b5-{digest}"
    return {"params": _aes(data.encode("utf-8"), EAPI_KEY, "ecb", "hex")}


def http_post(url: str, form: dict, cookie: str = DEFAULT_COOKIE, timeout: int = 25):
    body = urllib.parse.urlencode(form).encode()
    req = urllib.request.Request(
        url,
        data=body,
        method="POST",
        headers={
            "User-Agent": UA,
            "Referer": "https://music.163.com/",
            "Origin": "https://music.163.com",
            "Content-Type": "application/x-www-form-urlencoded",
            "Cookie": cookie,
            "Accept-Encoding": "identity",
        },
    )
    t0 = time.time()
    try:
        with urllib.request.urlopen(req, timeout=timeout) as resp:
            raw = resp.read()
            if resp.headers.get("Content-Encoding") == "gzip":
                raw = gzip.decompress(raw)
            try:
                data = json.loads(raw.decode("utf-8"))
            except Exception:  # noqa: BLE001
                data = {"_non_json": raw[:300].decode("utf-8", "replace"), "_len": len(raw)}
            return resp.status, data, time.time() - t0
    except urllib.error.HTTPError as e:
        return e.code, {"_http_error": e.read()[:300].decode("utf-8", "replace")}, time.time() - t0


def weapi(path: str, payload: dict, cookie: str = DEFAULT_COOKIE):
    return http_post(BASE_URL + path, encrypt_weapi(payload), cookie=cookie)


def eapi(api_path: str, payload: dict, host: str = "https://interface3.music.163.com"):
    url = api_path.replace("/api/", "/eapi/")
    return http_post(host + url, encrypt_eapi(api_path, payload))


def report(name: str, ok: bool, detail: str):
    RESULTS.append({"name": name, "ok": ok, "detail": detail})
    print(f"[{'PASS' if ok else 'FAIL'}] {name}: {detail}", flush=True)


def probe_audio_url(url: str):
    """拉前 1KB 验证直链是否真的能出音频字节。"""
    candidates = [url]
    if url.startswith("http://"):
        candidates.append("https://" + url[len("http://"):])
    for cand in candidates:
        req = urllib.request.Request(
            cand,
            headers={"User-Agent": UA, "Referer": "https://music.163.com/", "Range": "bytes=0-1023"},
        )
        try:
            with urllib.request.urlopen(req, timeout=20) as resp:
                chunk = resp.read(1024)
                return {
                    "ok": len(chunk) > 0 and resp.status in (200, 206),
                    "scheme": cand.split("://")[0],
                    "status": resp.status,
                    "content_type": resp.headers.get("Content-Type"),
                    "bytes": len(chunk),
                    "content_range": resp.headers.get("Content-Range"),
                }
        except Exception as exc:  # noqa: BLE001
            last = f"{type(exc).__name__}: {exc}"
    return {"ok": False, "error": last}


def main():
    out = {}

    # 1. 匿名账号接口
    st, d, dt = weapi("/weapi/nuser/account/get", {})
    ok = st == 200 and d.get("code") == 200 and d.get("account") is None
    report("nuser/account/get (匿名)", ok, f"http={st} code={d.get('code')} account={d.get('account')} t={dt:.2f}s")

    # 2. 搜索（cloudsearch，失败再试旧 search 接口）
    query = "周杰伦 晴天"
    song = None
    used = None
    st, d, dt = weapi(
        "/weapi/cloudsearch/pc",
        {"s": query, "type": 1, "limit": 5, "offset": 0, "total": True},
    )
    songs = ((d.get("result") or {}).get("songs")) or []
    if st == 200 and songs:
        used = "cloudsearch/pc"
    else:
        st2, d2, dt2 = weapi(
            "/weapi/search/get",
            {"s": query, "type": 1, "limit": 5, "offset": 0},
        )
        songs2 = ((d2.get("result") or {}).get("songs")) or []
        if st2 == 200 and songs2:
            used = "search/get"
            st, d, dt, songs = st2, d2, dt2, songs2
    if songs:
        song = songs[0]
        report(
            f"搜索 ({used})",
            True,
            f"http={st} {len(songs)} 首，第一首 id={song.get('id')} "
            f"name={song.get('name')!r} 歌手={[a.get('name') for a in (song.get('ar') or [])]} "
            f"专辑={(song.get('al') or {}).get('name')!r} dt={song.get('dt')} fee={song.get('fee')} t={dt:.2f}s",
        )
    else:
        report("搜索", False, f"http={st} code={d.get('code')} body={json.dumps(d, ensure_ascii=False)[:200]}")

    if not song:
        print("搜索失败，后续依赖歌曲 id 的探测跳过")
        song_id = 186016  # 晴天 fallback
    else:
        song_id = song.get("id")

    out["first_song"] = {
        "id": song_id,
        "name": (song or {}).get("name"),
        "ar": [a.get("name") for a in ((song or {}).get("ar") or [])],
        "al": ((song or {}).get("al") or {}).get("name"),
        "dt": (song or {}).get("dt"),
        "fee": (song or {}).get("fee"),
    }

    # 3. weapi v1 播放地址（standard）
    st, d, dt = weapi(
        "/weapi/song/enhance/player/url/v1",
        {"ids": f"[{song_id}]", "level": "standard", "encodeType": "mp3"},
    )
    data = d.get("data") or []
    item = data[0] if data else {}
    url = item.get("url")
    out["url_v1_standard"] = {
        "http": st, "code": d.get("code"), "level": item.get("level"),
        "br": item.get("br"), "size": item.get("size"),
        "has_url": bool(url), "freeTrialInfo": item.get("freeTrialInfo"),
    }
    report(
        "weapi song/enhance/player/url/v1 (standard, 匿名)",
        st == 200 and d.get("code") == 200 and bool(url),
        f"http={st} code={d.get('code')} level={item.get('level')} br={item.get('br')} "
        f"size={item.get('size')} trial={item.get('freeTrialInfo')} t={dt:.2f}s",
    )
    if url:
        audio = probe_audio_url(url)
        out["audio_probe"] = audio
        report("音频直链拉取前 1KB", audio.get("ok", False), json.dumps(audio, ensure_ascii=False))

    # 4. weapi v1 播放地址（lossless，匿名对照）
    st, d, dt = weapi(
        "/weapi/song/enhance/player/url/v1",
        {"ids": f"[{song_id}]", "level": "lossless", "encodeType": "flac"},
    )
    data = d.get("data") or []
    item = data[0] if data else {}
    out["url_v1_lossless"] = {
        "http": st, "code": d.get("code"), "level": item.get("level"),
        "br": item.get("br"), "size": item.get("size"), "has_url": bool(item.get("url")),
        "freeTrialInfo": item.get("freeTrialInfo"),
    }
    report(
        "weapi url/v1 (lossless, 匿名)",
        st == 200 and d.get("code") == 200,
        f"http={st} code={d.get('code')} level={item.get('level')} br={item.get('br')} "
        f"has_url={bool(item.get('url'))} trial={item.get('freeTrialInfo')} t={dt:.2f}s",
    )

    # 5. 经典 url 接口（br）
    st, d, dt = weapi(
        "/weapi/song/enhance/player/url",
        {"ids": f"[{song_id}]", "br": 128000},
    )
    data = d.get("data") or []
    item = data[0] if data else {}
    out["url_classic"] = {
        "http": st, "code": d.get("code"), "br": item.get("br"),
        "size": item.get("size"), "has_url": bool(item.get("url")),
    }
    report(
        "weapi song/enhance/player/url (br=128000, 匿名)",
        st == 200 and d.get("code") == 200 and bool(item.get("url")),
        f"http={st} code={d.get('code')} br={item.get('br')} has_url={bool(item.get('url'))} t={dt:.2f}s",
    )

    # 6. 歌单详情（榜单 3778678 热歌榜，匿名公开）
    playlist_id = 3778678
    st, d, dt = weapi("/weapi/v6/playlist/detail", {"id": playlist_id, "n": 1000, "s": 8})
    pl = d.get("playlist") or {}
    track_ids = [t.get("id") for t in (pl.get("trackIds") or []) if t.get("id")]
    out["playlist_detail"] = {
        "http": st, "code": d.get("code"), "name": pl.get("name"),
        "trackIds": len(track_ids), "tracks": len(pl.get("tracks") or []),
        "coverImgUrl": pl.get("coverImgUrl"),
    }
    report(
        "weapi v6/playlist/detail (公开榜单)",
        st == 200 and d.get("code") == 200 and len(track_ids) > 0,
        f"http={st} code={d.get('code')} name={pl.get('name')!r} trackIds={len(track_ids)} "
        f"tracks={len(pl.get('tracks') or [])} t={dt:.2f}s",
    )

    # 7. 批量歌曲详情 v3/song/detail
    if track_ids:
        ids3 = track_ids[:3]
        c = json.dumps([{"id": i} for i in ids3], separators=(",", ":"))
        st, d, dt = weapi("/weapi/v3/song/detail", {"c": c})
        songs = d.get("songs") or []
        ok = st == 200 and d.get("code") == 200 and len(songs) == len(ids3)
        out["song_detail"] = {
            "http": st, "code": d.get("code"), "asked": len(ids3), "got": len(songs),
            "names": [s.get("name") for s in songs],
        }
        report(
            "weapi v3/song/detail (批量 3 首)",
            ok,
            f"http={st} code={d.get('code')} got={len(songs)}/{len(ids3)} names={[s.get('name') for s in songs]} t={dt:.2f}s",
        )

    # 8. 歌词
    st, d, dt = weapi(
        "/weapi/song/lyric",
        {"id": song_id, "lv": -1, "kv": -1, "tv": -1, "rv": -1, "_nmclfl": 1},
    )
    lrc = ((d.get("lrc") or {}).get("lyric")) or ""
    tlyric = ((d.get("tlyric") or {}).get("lyric")) or ""
    out["lyric"] = {"http": st, "code": d.get("code"), "lrc_len": len(lrc), "tlyric_len": len(tlyric)}
    report(
        "weapi song/lyric",
        st == 200 and d.get("code") == 200 and len(lrc) > 0,
        f"http={st} code={d.get('code')} lrc={len(lrc)} 字符 tlyric={len(tlyric)} 字符 t={dt:.2f}s",
    )

    # 9. 扫码登录：unikey + 一次轮询
    st, d, dt = weapi("/weapi/login/qrcode/unikey", {"type": 3})
    unikey = d.get("unikey")
    out["qr_unikey"] = {"http": st, "code": d.get("code"), "has_unikey": bool(unikey)}
    report(
        "weapi login/qrcode/unikey",
        st == 200 and d.get("code") == 200 and bool(unikey),
        f"http={st} code={d.get('code')} has_unikey={bool(unikey)} t={dt:.2f}s",
    )
    if unikey:
        st, d, dt = weapi("/weapi/login/qrcode/client/login", {"key": unikey, "type": 3})
        out["qr_check"] = {"http": st, "code": d.get("code"), "message": d.get("message")}
        report(
            "weapi login/qrcode/client/login (未扫码)",
            st == 200 and d.get("code") in (800, 801, 802),
            f"http={st} code={d.get('code')} message={d.get('message')!r} t={dt:.2f}s",
        )

    # 10. eapi 对照（匿名搜索，看 2026 年是否还可用）
    try:
        st, d, dt = eapi("/api/cloudsearch/pc", {"s": query, "type": 1, "limit": 3, "offset": 0, "total": True})
        songs = ((d.get("result") or {}).get("songs")) or []
        out["eapi_search"] = {"http": st, "code": d.get("code"), "songs": len(songs)}
        report(
            "eapi /api/cloudsearch/pc (匿名对照)",
            st == 200 and d.get("code") == 200 and len(songs) > 0,
            f"http={st} code={d.get('code')} songs={len(songs)} t={dt:.2f}s",
        )
    except Exception as exc:  # noqa: BLE001
        report("eapi /api/cloudsearch/pc (匿名对照)", False, f"{type(exc).__name__}: {exc}")

    # 汇总
    print("\n==== 汇总 ====")
    passed = sum(1 for r in RESULTS if r["ok"])
    for r in RESULTS:
        print(f"{'PASS' if r['ok'] else 'FAIL'}  {r['name']}")
    print(f"{passed}/{len(RESULTS)} 通过")

    result_path = os.path.join(os.path.dirname(os.path.abspath(__file__)), "probe_result.json")
    with open(result_path, "w", encoding="utf-8") as f:
        json.dump({"time": time.strftime("%Y-%m-%d %H:%M:%S"), "results": RESULTS, "raw": out},
                  f, ensure_ascii=False, indent=2)
    print(f"结果已写入 {result_path}")


if __name__ == "__main__":
    sys.exit(main())
