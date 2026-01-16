#!/bin/bash
cd $(dirname $0)
DRIVER_PATH=$(pwd)
DRIVER_DIR_UNIX=$(realpath "$DRIVER_PATH")

## check if _metabase directory exists,if not ,git clone it
if [ ! -d "../_metabase" ]; then
  echo "Error: _metabase directory not found in parent directory."
  git clone --depth 1 https://github.com/metabase/metabase.git ../_metabase
fi

## check again if _metabase directory exists, if not ,exit with error
if [ ! -d "../_metabase" ]; then
  echo "Error: _metabase directory not found in parent directory even after cloning."
  exit 1
fi

cd ../_metabase

clojure \
	-Sdeps "{:aliases {:informix {:extra-deps {com.metabase/informix-driver {:local/root \"$DRIVER_DIR_UNIX\""}}}}}" \
	-X:build:informix \
	build-drivers.build-driver/build-driver! \
	"{:driver :informix, :project-dir \"$DRIVER_DIR_UNIX\", :target-dir \"$DRIVER_DIR_UNIX\"}"