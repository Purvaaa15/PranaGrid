COMPOSE_FILE := infrastructure/docker/docker-compose.yml
ENV_FILE := .env

.PHONY: help infra-up infra-down infra-ps infra-logs infra-stats infra-topics infra-reset

help:
	@echo "PranaGrid Infrastructure Commands:"
	@echo "  make infra-up      - Start Phase 0 infrastructure (Redpanda, PostgreSQL, Redis)"
	@echo "  make infra-down    - Stop infrastructure containers (preserves volumes)"
	@echo "  make infra-ps      - Show container status and health"
	@echo "  make infra-logs    - Tail container logs"
	@echo "  make infra-stats   - Show current CPU/memory usage snapshot"
	@echo "  make infra-topics  - Create initial Redpanda topics and DLQs"
	@echo "  make infra-reset   - Stop containers AND delete persistent volumes (destructive)"

infra-up:
	docker compose --env-file $(ENV_FILE) -f $(COMPOSE_FILE) up -d --wait

infra-down:
	docker compose --env-file $(ENV_FILE) -f $(COMPOSE_FILE) down

infra-ps:
	docker compose --env-file $(ENV_FILE) -f $(COMPOSE_FILE) ps

infra-logs:
	docker compose --env-file $(ENV_FILE) -f $(COMPOSE_FILE) logs -f --tail=100

infra-stats:
	docker stats --no-stream pranagrid-redpanda pranagrid-postgres pranagrid-redis

infra-topics:
	bash infrastructure/scripts/create-topics.sh

infra-reset:
	docker compose --env-file $(ENV_FILE) -f $(COMPOSE_FILE) down -v
