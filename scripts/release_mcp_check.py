#!/usr/bin/env python3
"""Read GitHub Actions state through the authenticated local GitHub MCP bridge.

This diagnostic helper never prints or stores access tokens. It requires the
user's existing github-mcp-server configuration and only performs REST requests
that the user has explicitly authorized for the Ophoto release task.
"""
import json
import os
import subprocess
import sys


def call(method: str, arguments: dict) -> dict:
    command = [
        os.environ.get("OPHOTO_GITHUB_MCP", r"F:\项目\mcp_bridge\github-mcp\github-mcp-server.exe"),
        "stdio",
    ]
    requests = [
        {"jsonrpc": "2.0", "id": 1, "method": "initialize", "params": {
            "protocolVersion": "2025-03-26", "capabilities": {},
            "clientInfo": {"name": "ophoto-release-check", "version": "1.0"},
        }},
        {"jsonrpc": "2.0", "method": "notifications/initialized"},
        {"jsonrpc": "2.0", "id": 2, "method": "tools/call", "params": {
            "name": method, "arguments": arguments,
        }},
    ]
    process = subprocess.run(command, input="\n".join(json.dumps(item) for item in requests),
                             capture_output=True, text=True, encoding="utf-8", timeout=90)
    if process.returncode:
        raise RuntimeError("GitHub MCP request failed; no credentials were logged.")
    for line in process.stdout.splitlines():
        try:
            message = json.loads(line)
        except json.JSONDecodeError:
            continue
        if message.get("id") == 2:
            return message
    raise RuntimeError("GitHub MCP returned no result.")


if __name__ == "__main__":
    print(json.dumps(call(sys.argv[1], json.loads(sys.argv[2])), ensure_ascii=False, indent=2))
