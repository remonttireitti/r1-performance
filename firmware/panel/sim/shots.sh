#!/bin/bash
cd "$(dirname "$0")" && ./build.sh 2>&1 | grep -E "rror|undefined|ei loydy" ; true
