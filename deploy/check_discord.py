"""Check the configured guild and text channel before enabling the login gate."""
import json
import os
from pathlib import Path
from urllib.request import Request, urlopen
from urllib.error import HTTPError

settings = dict(line.split("=", 1) for line in Path(
    "proxy/files/plugins/aomonabridge/discord.properties").read_text().splitlines() if "=" in line)
token = os.environ["DISCORD_BOT_TOKEN"].strip()


def get(path):
    request = Request("https://discord.com/api/v10/" + path, headers={
        "Authorization": "Bot " + token, "User-Agent": "DiscordBot (https://github.com/aomona/mc-network, 1.0)"})
    try:
        with urlopen(request, timeout=15) as response:
            return json.load(response)
    except HTTPError as exc:
        raise SystemExit(f"Discord preflight HTTP {exc.code}. Check token, guild membership and channel access.") from None


if not settings["channel"].isdigit():
    raise SystemExit("Invalid Discord channel")
channel = get("channels/" + settings["channel"])
if channel.get("guild_id") != settings["guild"] or channel["type"] != 0:
    raise SystemExit("Expected a text channel in the configured Discord guild")
if not get("applications/@me")["flags"] & ((1 << 18) | (1 << 19)):
    raise SystemExit("Enable Message Content Intent in Discord Developer Portal")
print("Discord channel and message content intent verified")
