.PHONY: help init up down restart status logs rcon backup build-plugin papi flat-panes sky-spawn ranks datapacks pregen test validate

SHELL := /usr/bin/env bash
RADIUS ?= 3000

help: ## Show available targets
	@awk 'BEGIN {FS = ":.*## "}; /^[a-zA-Z_-]+:.*## / {printf "  \033[36m%-13s\033[0m %s\n", $$1, $$2}' $(MAKEFILE_LIST)

init: ## Create .env from .env.example with a random RCON_PASSWORD
	@if [ -f .env ]; then \
		echo ".env already exists — leaving it untouched."; \
	else \
		cp .env.example .env; \
		RAND=$$(python3 -c 'import secrets; print(secrets.token_urlsafe(24))'); \
		sed -i "s|^RCON_PASSWORD=.*|RCON_PASSWORD=$$RAND|" .env; \
		echo "Created .env with a generated RCON_PASSWORD."; \
		echo "Edit .env and set PLAYIT_SECRET_KEY before running 'make up'."; \
		echo "For Bedrock NetherNet (playit.gg), also create data/plugins/Geyser-Spigot/nxs.token (chmod 600)."; \
	fi

up: ## Start all services in the background
	docker compose up -d

down: ## Stop all services cleanly
	docker compose down

restart: ## Restart mc-server
	docker compose restart mc-server

status: ## Show container health and status
	docker compose ps

logs: ## Follow mc-server logs
	docker compose logs -f mc-server

rcon: ## Open interactive RCON console
	docker compose exec mc-server rcon-cli

backup: ## Trigger an immediate world backup
	docker compose exec mc-backup backup now

build-plugin: ## Build CrossplayNav-1.0.0.jar using eclipse-temurin:25-jdk Docker image
	docker run --rm -v "$(CURDIR):/repo" eclipse-temurin:25-jdk bash -c "bash /repo/plugins-src/CrossplayNav/build.sh && chown $$(id -u):$$(id -g) /repo/data/plugins/CrossplayNav-1.0.0.jar"

papi: ## Download required PlaceholderAPI expansions and reload
	@for exp in Player Server Essentials Vault GriefPrevention; do \
		echo "> papi ecloud download $$exp"; \
		docker compose exec -T mc-server rcon-cli "papi ecloud download $$exp"; \
	done
	docker compose exec -T mc-server rcon-cli "papi reload"

flat-panes: ## Regenerate Bedrock flat 2D glass panes resource pack and Geyser mappings
	python3 scripts/build-bedrock-flat-panes.py

sky-spawn: ## Build AuthMe sky login barrier platform above spawn and write spawn.yml
	./scripts/setup-sky-spawn.sh

ranks: ## Configure LuckPerms ranks, permissions, and SMP gamerules
	./scripts/setup-ranks.sh

datapacks: ## Download missing 26.3 structure datapacks into data/world/datapacks
	./scripts/setup-datapacks.sh

pregen: ## Pre-generate overworld chunks via Chunky (override with RADIUS=5000)
	./scripts/pregen.sh world $(RADIUS)

test: ## Ping Java (25565) and Bedrock (19132) endpoints
	python3 test_server.py

validate: ## Validate Docker Compose config, YAML files, and scripts
	@PLAYIT_SECRET_KEY=$${PLAYIT_SECRET_KEY:-dummy} RCON_PASSWORD=$${RCON_PASSWORD:-dummy} docker compose config --quiet && echo "COMPOSE_OK"
	@python3 -c 'import glob, sys\ntry:\n import yaml\nexcept ImportError:\n print("YAML_SKIP (PyYAML not installed)"); sys.exit(0)\nfiles = sorted(glob.glob("**/*.yml", recursive=True))\n[yaml.safe_load(open(f, encoding="utf-8")) for f in files]\nprint(f"YAML_OK ({len(files)} files)")'
	@python3 -m py_compile test_server.py test_bedrock.py scripts/build-bedrock-flat-panes.py && bash -n scripts/setup-ranks.sh scripts/setup-datapacks.sh scripts/pregen.sh scripts/setup-sky-spawn.sh plugins-src/CrossplayNav/build.sh && echo "SCRIPTS_OK"
