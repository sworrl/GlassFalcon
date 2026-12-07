# Local plugins (private, gitignored)

Drop private or customized GlassFalcon plugins here. Nothing under plugins/local/ is committed.

- Put Kotlin plugin source under plugins/local/kotlin/ (package dev.glassfalcon.core.plugin.local
  or anything you like). The app build adds this as a source dir automatically.
- Register a plugin by adding it to PluginRegistry.all in your working tree.
