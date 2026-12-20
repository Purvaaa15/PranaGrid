package main

import (
	"context"
	"encoding/json"
	"flag"
	"fmt"
	"os"
	"time"

	"github.com/Purvaaa15/PranaGrid/services/telemetry-service/internal/domain"
	"github.com/Purvaaa15/PranaGrid/services/telemetry-service/internal/grpcapi"
	"google.golang.org/grpc"
	"google.golang.org/grpc/credentials/insecure"
)

func main() {
	addr := flag.String("addr", "127.0.0.1:50051", "gRPC server address")
	caseID := flag.String("case", "SIM-CASE-BREACH-02", "Case ID to query")
	flag.Parse()

	ctx, cancel := context.WithTimeout(context.Background(), 10*time.Second)
	defer cancel()

	conn, err := grpc.NewClient(*addr,
		grpc.WithTransportCredentials(insecure.NewCredentials()),
		grpc.WithDefaultCallOptions(grpc.CallContentSubtype(grpcapi.JSONCodecName)),
	)
	if err != nil {
		fmt.Fprintf(os.Stderr, "dial error: %v\n", err)
		os.Exit(1)
	}
	defer func() { _ = conn.Close() }()

	req := &grpcapi.CaseRequest{CaseID: *caseID}

	var latest domain.TelemetryPoint
	if err := conn.Invoke(ctx, "/pranagrid.telemetry.v1.TelemetryService/GetLatestTelemetry", req, &latest); err != nil {
		fmt.Fprintf(os.Stderr, "GetLatestTelemetry failed: %v\n", err)
		os.Exit(1)
	}
	printResult("GetLatestTelemetry", latest)

	var viability domain.ViabilityAssessment
	if err := conn.Invoke(ctx, "/pranagrid.telemetry.v1.TelemetryService/GetLiveViability", req, &viability); err != nil {
		fmt.Fprintf(os.Stderr, "GetLiveViability failed: %v\n", err)
		os.Exit(1)
	}
	printResult("GetLiveViability", viability)

	var status domain.TransportStatus
	if err := conn.Invoke(ctx, "/pranagrid.telemetry.v1.TelemetryService/GetTransportStatus", req, &status); err != nil {
		fmt.Fprintf(os.Stderr, "GetTransportStatus failed: %v\n", err)
		os.Exit(1)
	}
	printResult("GetTransportStatus", status)

	// Verify server-streaming RPC receives immediate snapshot
	sd := &grpc.StreamDesc{StreamName: "StreamTelemetry", ServerStreams: true}
	stream, err := conn.NewStream(ctx, sd, "/pranagrid.telemetry.v1.TelemetryService/StreamTelemetry")
	if err != nil {
		fmt.Fprintf(os.Stderr, "StreamTelemetry open failed: %v\n", err)
		os.Exit(1)
	}
	if err := stream.SendMsg(req); err != nil {
		fmt.Fprintf(os.Stderr, "StreamTelemetry send failed: %v\n", err)
		os.Exit(1)
	}
	if err := stream.CloseSend(); err != nil {
		fmt.Fprintf(os.Stderr, "StreamTelemetry closeSend failed: %v\n", err)
		os.Exit(1)
	}
	var streamed domain.TelemetryPoint
	if err := stream.RecvMsg(&streamed); err != nil {
		fmt.Fprintf(os.Stderr, "StreamTelemetry recv failed: %v\n", err)
		os.Exit(1)
	}
	printResult("StreamTelemetry[0]", streamed)
}

func printResult(name string, v any) {
	b, _ := json.Marshal(v)
	fmt.Printf("[gRPC OK] %s => %s\n", name, string(b))
}
