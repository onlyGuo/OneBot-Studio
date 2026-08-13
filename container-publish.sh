#!/bin/sh
set -eu

if ! command -v container >/dev/null 2>&1; then
  echo "Apple Container is required: https://github.com/apple/container/releases" >&2
  exit 1
fi

if [ "$#" -lt 1 ] || [ "$#" -gt 2 ]; then
  echo "Usage: $0 <registry/image> [tag]" >&2
  echo "Example: $0 docker.io/your-name/onebot-studio latest" >&2
  exit 2
fi

image="$1"
tag="${2:-latest}"
reference="${image}:${tag}"

./mvnw clean package
cp target/onebot-studio-0.0.1-SNAPSHOT.jar onebot-studio.jar
trap 'rm -f onebot-studio.jar' EXIT INT TERM
container build --arch arm64 --arch amd64 --tag "$reference" --file Dockerfile .
container image push "$reference"

echo "Published $reference"
