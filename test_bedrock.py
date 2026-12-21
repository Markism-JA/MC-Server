#!/usr/bin/env python3
"""Backwards-compatible wrapper that pings only the Bedrock/Geyser UDP endpoint."""

import sys

from test_server import main

if __name__ == "__main__":
    if "--bedrock-only" not in sys.argv:
        sys.argv.append("--bedrock-only")
    sys.exit(main())
