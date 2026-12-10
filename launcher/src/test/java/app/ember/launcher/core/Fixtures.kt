package app.ember.launcher.core

/** Trimmed copies of real Mojang / Fabric payload shapes. */
object Fixtures {
  val modernVersion = """
  {
    "id": "1.20.1", "type": "release", "mainClass": "net.minecraft.client.main.Main",
    "assets": "5", "assetIndex": {"id":"5","sha1":"aa","size":10,"totalSize":99,"url":"https://example.test/5.json"},
    "javaVersion": {"component":"java-runtime-gamma","majorVersion":17},
    "downloads": {"client": {"sha1":"cc","size":3,"url":"https://example.test/client.jar"}},
    "logging": {"client": {"argument":"-Dlog4j.configurationFile=${'$'}{path}","file":{"id":"client-1.12.xml","sha1":"dd","size":4,"url":"https://example.test/log.xml"},"type":"log4j2-xml"}},
    "arguments": {
      "game": ["--username","${'$'}{auth_player_name}","--version","${'$'}{version_name}","--accessToken","${'$'}{auth_access_token}",
        {"rules":[{"action":"allow","features":{"is_demo_user":true}}],"value":"--demo"},
        {"rules":[{"action":"allow","features":{"has_custom_resolution":true}}],"value":["--width","${'$'}{resolution_width}","--height","${'$'}{resolution_height}"]}],
      "jvm": [
        {"rules":[{"action":"allow","os":{"name":"osx"}}],"value":["-XstartOnFirstThread"]},
        {"rules":[{"action":"allow","os":{"name":"windows"}}],"value":"-Dwindows=1"},
        "-Djava.library.path=${'$'}{natives_directory}","-cp","${'$'}{classpath}"]
    },
    "libraries": [
      {"name":"com.mojang:brigadier:1.1.8","downloads":{"artifact":{"path":"com/mojang/brigadier/1.1.8/brigadier-1.1.8.jar","sha1":"b1","size":10,"url":"https://libraries.minecraft.net/com/mojang/brigadier/1.1.8/brigadier-1.1.8.jar"}}},
      {"name":"org.lwjgl:lwjgl:3.3.1","downloads":{"artifact":{"path":"org/lwjgl/lwjgl/3.3.1/lwjgl-3.3.1.jar","sha1":"b2","size":10,"url":"https://x/lwjgl.jar"}}},
      {"name":"org.lwjgl:lwjgl:3.3.1:natives-linux","rules":[{"action":"allow","os":{"name":"linux"}}],"downloads":{"artifact":{"path":"org/lwjgl/lwjgl/3.3.1/lwjgl-3.3.1-natives-linux.jar","sha1":"b3","size":10,"url":"https://x/n.jar"}}},
      {"name":"ca.weblite:java-objc-bridge:1.1","rules":[{"action":"allow","os":{"name":"osx"}}],"downloads":{"artifact":{"path":"a/b.jar","sha1":"b4","size":1,"url":"https://x/b.jar"}}},
      {"name":"org.apache.logging.log4j:log4j-core:2.19.0","downloads":{"artifact":{"path":"org/apache/logging/log4j/log4j-core/2.19.0/log4j-core-2.19.0.jar","sha1":"b5","size":10,"url":"https://x/l.jar"}}}
    ]
  }""".trimIndent()

  val legacyVersion = """
  {
    "id": "1.8.9", "type": "release", "mainClass": "net.minecraft.client.main.Main",
    "minecraftArguments": "--username ${'$'}{auth_player_name} --version ${'$'}{version_name} --gameDir ${'$'}{game_directory} --assetsDir ${'$'}{assets_root} --assetIndex ${'$'}{assets_index_name} --uuid ${'$'}{auth_uuid} --accessToken ${'$'}{auth_access_token} --userType ${'$'}{user_type}",
    "assets": "1.8", "assetIndex": {"id":"1.8","sha1":"aa","size":10,"url":"https://example.test/1.8.json"},
    "downloads": {"client": {"sha1":"cc","size":3,"url":"https://example.test/client.jar"}},
    "libraries": [
      {"name":"org.lwjgl.lwjgl:lwjgl-platform:2.9.4-nightly-20150209","natives":{"linux":"natives-linux"},"downloads":{"classifiers":{"natives-linux":{"path":"p","sha1":"z","size":1,"url":"https://x/p"}}}},
      {"name":"net.sf.jopt-simple:jopt-simple:4.6","downloads":{"artifact":{"path":"net/sf/jopt-simple/jopt-simple/4.6/jopt-simple-4.6.jar","sha1":"j","size":5,"url":"https://x/j.jar"}}}
    ]
  }""".trimIndent()

  val fabricProfile = """
  {
    "id": "fabric-loader-0.16.9-1.20.1", "inheritsFrom": "1.20.1", "type": "release",
    "mainClass": "net.fabricmc.loader.impl.launch.knot.KnotClient",
    "arguments": {"game": [], "jvm": ["-DFabricMcEmu= net.minecraft.client.main.Main "]},
    "libraries": [
      {"name":"net.fabricmc:fabric-loader:0.16.9","url":"https://maven.fabricmc.net/"},
      {"name":"org.apache.logging.log4j:log4j-core:2.99.0","url":"https://maven.fabricmc.net/"}
    ]
  }""".trimIndent()
}
