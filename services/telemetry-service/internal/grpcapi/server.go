package grpcapi

import (
	"context"
	"sync"

	"github.com/Purvaaa15/PranaGrid/services/telemetry-service/internal/cache"
	"github.com/Purvaaa15/PranaGrid/services/telemetry-service/internal/domain"
	"github.com/Purvaaa15/PranaGrid/services/telemetry-service/internal/store"
	"google.golang.org/grpc"
	"google.golang.org/grpc/codes"
	"google.golang.org/grpc/status"
)

// CaseRequest matches contracts/protobuf/telemetry.proto.
type CaseRequest struct {
	CaseID string `json:"case_id"`
}

// ServiceServer exposes the 4 required gRPC RPCs.
type ServiceServer interface {
	GetLiveViability(ctx context.Context, req *CaseRequest) (*domain.ViabilityAssessment, error)
	GetLatestTelemetry(ctx context.Context, req *CaseRequest) (*domain.TelemetryPoint, error)
	GetTransportStatus(ctx context.Context, req *CaseRequest) (*domain.TransportStatus, error)
	StreamTelemetry(req *CaseRequest, stream grpc.ServerStream) error
}

// Server implements TelemetryService using Redis live state with PostgreSQL fallback.
type Server struct {
	store store.Store
	cache cache.LiveStateCache

	mu   sync.RWMutex
	subs map[string]map[chan domain.TelemetryPoint]struct{}
}

func NewServer(s store.Store, c cache.LiveStateCache) *Server {
	return &Server{
		store: s,
		cache: c,
		subs:  make(map[string]map[chan domain.TelemetryPoint]struct{}),
	}
}

func (s *Server) Broadcast(pt domain.TelemetryPoint) {
	s.mu.RLock()
	defer s.mu.RUnlock()
	for ch := range s.subs[pt.CaseID] {
		select {
		case ch <- pt:
		default:
			// Drop slow subscriber frame rather than blocking ingestion pipeline
		}
	}
}

func (s *Server) GetLiveViability(ctx context.Context, req *CaseRequest) (*domain.ViabilityAssessment, error) {
	if req == nil || req.CaseID == "" {
		return nil, status.Error(codes.InvalidArgument, "case_id is required")
	}
	v, err := s.cache.GetViability(ctx, req.CaseID)
	if err != nil {
		return nil, status.Errorf(codes.Internal, "cache error: %v", err)
	}
	if v == nil {
		return nil, status.Errorf(codes.NotFound, "no live viability state for case %s", req.CaseID)
	}
	return v, nil
}

func (s *Server) GetLatestTelemetry(ctx context.Context, req *CaseRequest) (*domain.TelemetryPoint, error) {
	if req == nil || req.CaseID == "" {
		return nil, status.Error(codes.InvalidArgument, "case_id is required")
	}
	pt, err := s.cache.GetLatestTelemetry(ctx, req.CaseID)
	if err == nil && pt != nil {
		return pt, nil
	}
	dbPt, err := s.store.GetLatestReading(ctx, req.CaseID)
	if err != nil {
		return nil, status.Errorf(codes.NotFound, "no telemetry found for case %s", req.CaseID)
	}
	return &dbPt, nil
}

func (s *Server) GetTransportStatus(ctx context.Context, req *CaseRequest) (*domain.TransportStatus, error) {
	if req == nil || req.CaseID == "" {
		return nil, status.Error(codes.InvalidArgument, "case_id is required")
	}
	st, err := s.cache.GetTransportStatus(ctx, req.CaseID)
	if err == nil && st != nil {
		return st, nil
	}
	tc, err := s.store.GetCase(ctx, req.CaseID)
	if err != nil {
		return nil, status.Errorf(codes.NotFound, "transport case not found: %s", req.CaseID)
	}
	out := &domain.TransportStatus{
		CaseID: tc.CaseID, AmbulanceID: tc.AmbulanceID, ProductType: tc.ProductType,
		Status: tc.Status, SensorOnline: tc.SensorOnline, BreachActive: tc.BreachActive,
		LastTelemetryAt: tc.LastTelemetryAt,
	}
	if dbPt, err := s.store.GetLatestReading(ctx, req.CaseID); err == nil {
		out.Latest = &dbPt
	}
	return out, nil
}

func (s *Server) StreamTelemetry(req *CaseRequest, stream grpc.ServerStream) error {
	if req == nil || req.CaseID == "" {
		return status.Error(codes.InvalidArgument, "case_id is required")
	}
	ch := make(chan domain.TelemetryPoint, 16)
	s.mu.Lock()
	if s.subs[req.CaseID] == nil {
		s.subs[req.CaseID] = make(map[chan domain.TelemetryPoint]struct{})
	}
	s.subs[req.CaseID][ch] = struct{}{}
	s.mu.Unlock()

	defer func() {
		s.mu.Lock()
		delete(s.subs[req.CaseID], ch)
		if len(s.subs[req.CaseID]) == 0 {
			delete(s.subs, req.CaseID)
		}
		s.mu.Unlock()
	}()

	// Send latest snapshot immediately if available
	if pt, err := s.cache.GetLatestTelemetry(stream.Context(), req.CaseID); err == nil && pt != nil {
		if err := stream.SendMsg(pt); err != nil {
			return err
		}
	}

	for {
		select {
		case <-stream.Context().Done():
			return nil
		case pt := <-ch:
			if err := stream.SendMsg(&pt); err != nil {
				return err
			}
		}
	}
}

func RegisterTelemetryService(grpcServer *grpc.Server, srv ServiceServer) {
	grpcServer.RegisterService(&TelemetryServiceDesc, srv)
}

var TelemetryServiceDesc = grpc.ServiceDesc{
	ServiceName: "pranagrid.telemetry.v1.TelemetryService",
	HandlerType: (*ServiceServer)(nil),
	Methods: []grpc.MethodDesc{
		{MethodName: "GetLiveViability", Handler: getLiveViabilityHandler},
		{MethodName: "GetLatestTelemetry", Handler: getLatestTelemetryHandler},
		{MethodName: "GetTransportStatus", Handler: getTransportStatusHandler},
	},
	Streams: []grpc.StreamDesc{
		{StreamName: "StreamTelemetry", Handler: streamTelemetryHandler, ServerStreams: true},
	},
	Metadata: "contracts/protobuf/telemetry.proto",
}

func getLiveViabilityHandler(srv any, ctx context.Context, dec func(any) error, _ grpc.UnaryServerInterceptor) (any, error) {
	in := new(CaseRequest)
	if err := dec(in); err != nil {
		return nil, err
	}
	return srv.(ServiceServer).GetLiveViability(ctx, in)
}

func getLatestTelemetryHandler(srv any, ctx context.Context, dec func(any) error, _ grpc.UnaryServerInterceptor) (any, error) {
	in := new(CaseRequest)
	if err := dec(in); err != nil {
		return nil, err
	}
	return srv.(ServiceServer).GetLatestTelemetry(ctx, in)
}

func getTransportStatusHandler(srv any, ctx context.Context, dec func(any) error, _ grpc.UnaryServerInterceptor) (any, error) {
	in := new(CaseRequest)
	if err := dec(in); err != nil {
		return nil, err
	}
	return srv.(ServiceServer).GetTransportStatus(ctx, in)
}

func streamTelemetryHandler(srv any, stream grpc.ServerStream) error {
	in := new(CaseRequest)
	if err := stream.RecvMsg(in); err != nil {
		return err
	}
	return srv.(ServiceServer).StreamTelemetry(in, stream)
}
