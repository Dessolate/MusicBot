#!/bin/sh

# This will cause the script to run in a loop so that the bot auto-restarts
# when you use the shutdown command
LOOP=true

# The bot file to run
JAR=JMusicBot-DAVE.jar

# Run from the folder this script is in, so it finds the jar and config.txt
cd "$(dirname "$0")" || exit 1

run() {
    java -Dnogui=true -jar "$JAR"
}

while
    run
    $LOOP
do
    continue
done