package grpcapi

import (
	"encoding/json"

	"google.golang.org/grpc/encoding"
)

const JSONCodecName = "pranagrid-json"

type jsonCodec struct{}

func (jsonCodec) Marshal(v any) ([]byte, error)      { return json.Marshal(v) }
func (jsonCodec) Unmarshal(data []byte, v any) error { return json.Unmarshal(data, v) }
func (jsonCodec) Name() string                       { return JSONCodecName }

func init() {
	// Allows standard HTTP/2 gRPC transport with typed Go structs without requiring
	// the protoc compiler binary on local Windows development laptops.
	// Canonical protobuf contract lives at contracts/protobuf/telemetry.proto.
	encoding.RegisterCodec(jsonCodec{})
}
