# forrásolandó: . scripts/env.sh — a projektmappában tartott eszközlánc
R=$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)
export ANDROID_HOME="$R/.tools/sdk" GRADLE_USER_HOME="$R/.tools/gradle-home"
export PATH="$ANDROID_HOME/platform-tools:$ANDROID_HOME/emulator:$PATH"
