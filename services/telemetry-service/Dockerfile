FROM golang:1.23-alpine AS build
WORKDIR /app
COPY go.mod go.sum* ./
RUN go mod download
COPY . .
RUN CGO_ENABLED=0 GOOS=linux go build -o /telemetry-service ./cmd/telemetry-service
RUN CGO_ENABLED=0 GOOS=linux go build -o /telemetry-simulator ./cmd/simulator

FROM alpine:3.21
RUN addgroup -S pranagrid && adduser -S pranagrid -G pranagrid
WORKDIR /app
COPY --from=build /telemetry-service /app/telemetry-service
COPY --from=build /telemetry-simulator /app/telemetry-simulator
COPY migrations /app/migrations
USER pranagrid
EXPOSE 50051 8082
HEALTHCHECK --interval=15s --timeout=5s --retries=5 --start-period=10s \
  CMD wget -qO- http://127.0.0.1:8082/healthz || exit 1
ENTRYPOINT ["/app/telemetry-service"]
