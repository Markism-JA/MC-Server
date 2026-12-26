.PHONY: help init up down restart status logs rcon backup local prod ranks datapacks floodgate-db build papi flat-panes sky-spawn test-plugins check-hooks pregen map-render test validate

SHELL := /usr/bin/env bash
RADIUS ?= 3000
PLUGIN ?=

help: ## Show available targets
	@awk 'BEGIN {FS = ":.*## "}; /^[a-zA-Z_-]+:.*## / {printf "  \033[36m%-10s\033[0m %s\n", $$1, $$2}' $(MAKEFILE_LIST)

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
	./scripts/compose-up.sh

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

local: ## Switch server configs to local testing mode (no playit.gg)
	./scripts/set-local-mode.sh

prod: ## Switch server configs back to production mode (playit.gg + proxy-protocol)
	./scripts/set-prod-mode.sh

ranks: ## Configure LuckPerms ranks, permissions, and SMP gamerules
	./scripts/setup-ranks.sh

datapacks: ## Download missing 26.3 structure datapacks into data/world/datapacks
	./scripts/setup-datapacks.sh

floodgate-db: ## Download Floodgate SQLite database extension for opt-in account linking
	./scripts/setup-floodgate-db.sh

build: ## Build custom plugins in plugins-src/ (filter with PLUGIN=Name)
	./scripts/build-plugins.sh $(PLUGIN)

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

test-plugins: ## Build and run offline tests for custom plugins (filter with PLUGIN=Name)
	./scripts/build-plugins.sh --test $(PLUGIN)

check-hooks: ## Verify CrossplayCore startup reflection hooks in latest.log
	python3 test_server.py --hooks-only --check-hooks data/logs/latest.log

pregen: ## Pre-generate overworld chunks via Chunky (override with RADIUS=5000)
	./scripts/pregen.sh world $(RADIUS)

map-render: ## Trigger background Squaremap fullrender for all dimensions
	@for w in world world_nether world_the_end; do \
		echo "> squaremap fullrender $$w"; \
		docker compose exec -T mc-server rcon-cli "squaremap fullrender $$w"; \
	done

test: ## Ping Java (25565) and Bedrock (19132) endpoints
	python3 test_server.py

validate: ## Validate Docker Compose config, YAML files, and scripts
	@PLAYIT_SECRET_KEY=$${PLAYIT_SECRET_KEY:-dummy} RCON_PASSWORD=$${RCON_PASSWORD:-dummy} ZROK_ENABLE_TOKEN=$${ZROK_ENABLE_TOKEN:-dummy} docker compose config --quiet && PLAYIT_SECRET_KEY=$${PLAYIT_SECRET_KEY:-dummy} RCON_PASSWORD=$${RCON_PASSWORD:-dummy} ZROK_ENABLE_TOKEN=$${ZROK_ENABLE_TOKEN:-dummy} docker compose -f docker-compose.yml -f docker-compose.ipv6.yml config --quiet && echo "COMPOSE_OK"
	@python3 -c 'import glob, yaml; files = sorted(glob.glob("**/*.yml", recursive=True)); [yaml.safe_load(open(f)) for f in files]; print(f"YAML_OK ({len(files)} files)")'
	@python3 -m py_compile test_server.py test_bedrock.py scripts/build-bedrock-flat-panes.py && sh -n scripts/zrok-entrypoint.sh && (shopt -s nullglob; bash -n scripts/*.sh plugins-src/*/build.sh) && echo "SCRIPTS_OK"
