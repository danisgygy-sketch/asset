#!/bin/bash
# Run every eye diagnostic section in its own Blender process (software Vulkan crashes in long render sessions).
cd "$(dirname "$0")/../.."
for part in closeup af gaze expr light views ref; do
  timeout 900 blender -b --factory-startup --python seo_yeon/tests/eye_diagnostics.py -- --only "$part" \
    > "seo_yeon/renders/_tmp/log_$part.txt" 2>&1 || echo "section $part FAILED (see seo_yeon/renders/_tmp/log_$part.txt)"
done
