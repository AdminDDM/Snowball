# Fabric QA fixture

This fixture is not shipped in the game JAR. Run it only in disposable worlds:
it changes the local test area and simulates vanilla input on a connected player.

Compile `src/SnowballQA.java` against the same 26.2 Java/Fabric classpath as the
mod. Package the compiled fixture and `resources/fabric.mod.json` into a
separate test JAR. Place it next to Snowball and Fabric API. Open a disposable
singleplayer world, or connect an unmodded 26.2 client to the test server.
The fixture plays a deterministic sequence through the game's server packet
handlers on a real player connection. It writes `qa-results.txt` in the
instance directory. No test code or test config is in the delivered mod JAR.
