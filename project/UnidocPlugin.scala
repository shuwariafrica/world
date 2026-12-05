import sbt._
import sbt.Keys._
import sbtunidoc.ScalaUnidocPlugin
import sbtunidoc.ScalaUnidocPlugin.autoImport._
import sbtunidoc.BaseUnidocPlugin.autoImport._
import mdoc.MdocPlugin
import mdoc.MdocPlugin.autoImport._

/** Plugin for managing Scaladoc/Unidoc settings for the `world` project. Must
  * be manually enabled on the root project to keep documentation settings
  * organised.
  *
  * This plugin requires MdocPlugin because it uses mdoc to preprocess
  * documentation files before Scaladoc generation, enabling dynamic variable
  * substitution.
  */
object WorldUnidocPlugin extends AutoPlugin:

  override def requires: Plugins = plugins.JvmPlugin && MdocPlugin && ScalaUnidocPlugin
  override def trigger: PluginTrigger = noTrigger // Manual activation required

  object autoImport:
    // Custom keys for documentation
    val documentationSourceLinks = settingKey[String]("Source link configuration for Scaladoc")
    val documentationFooter = settingKey[String]("Footer text for documentation")
    val generateUnidoc = taskKey[File]("Generate unified API documentation with static site")
    val preprocessDocs = taskKey[File]("Preprocess documentation with mdoc and copy assets")

  import autoImport._

  // All generated artefacts are derived from this docs project's own scope, so they
  // land under its project-scoped `target` (e.g. target/out/jvm/scala-<ver>/world-site).
  private val processedDocs = Def.setting((ThisProject / target).value / "mdoc-processed")
  private val documentationSite = Def.setting((ThisProject / target).value / "site")

  override def projectSettings: Seq[Setting[?]] = Seq(
    // Default documentation settings
    documentationSourceLinks := {
      val rev = sys.env.getOrElse("GIT_REVISION", "main")
      s"github://shuwariafrica/world/$rev"
    },
    documentationFooter := s"`world` - v${version.value}",

    // Configure mdoc to preprocess documentation with version variables
    mdocIn := (ThisProject / baseDirectory).value / "_docs",
    mdocOut := processedDocs.value / "_docs",
    mdocVariables := Map(
      "SCALA3_VERSION" -> scalaVersion.value,
      "JDK_VERSION" -> {
        val version = java.lang.Runtime.version()
        s"${version.feature()}.${version.interim()}.${version.update()}"
      },
      "VERSION" -> version.value
    ),

    // Suppress link hygiene warnings for API references mdoc can't validate
    mdocExtraArguments := Seq("--no-link-hygiene"),

    // Task to run mdoc and copy non-markdown assets
    preprocessDocs := Def.uncached {
      val log = streams.value.log

      // First run mdoc to process markdown files (mdoc is an InputTask)
      val _ = (Compile / mdoc).toTask("").value

      val docsRoot = (ThisProject / baseDirectory).value
      val mdocOutputRoot = mdocOut.value.getParentFile // == processedDocs.value

      // Copy sidebar.yml, rootdoc.md, _assets, _layouts if they exist
      val filesToCopy = List(
        docsRoot / "sidebar.yml" -> mdocOutputRoot / "sidebar.yml",
        docsRoot / "rootdoc.md" -> mdocOutputRoot / "rootdoc.md"
      )

      val dirsToCopy = List(
        docsRoot / "_assets" -> mdocOutputRoot / "_assets",
        docsRoot / "_layouts" -> mdocOutputRoot / "_layouts"
      )

      // Copy files
      filesToCopy.foreach { case (src, dest) =>
        if (src.exists()) {
          IO.copyFile(src, dest)
          log.info(s"Copied ${src.getName} to mdoc output")
        }
      }

      // Copy directories
      dirsToCopy.foreach { case (src, dest) =>
        if (src.exists()) {
          IO.copyDirectory(src, dest)
          log.info(s"Copied ${src.getName}/ to mdoc output")
        }
      }

      mdocOutputRoot
    },

    // Ensure unidoc depends on preprocessDocs for complete pipeline
    Compile / unidoc := (Compile / unidoc).dependsOn(preprocessDocs).value,

    // Enhanced Scaladoc options - these will be picked up by ScalaUnidoc.
    // Def.uncached because the body drives preprocessDocs (a side-effecting task).
    Compile / doc / scalacOptions ++= Def.uncached {
      // CRITICAL: Run mdoc (with asset copying) BEFORE generating Scaladoc
      val processedDocsDir = preprocessDocs.value

      val siteRoot = processedDocsDir.getAbsolutePath
      val projectUrl = "https://world.shuwari.africa"
      val socialLinks = Seq("github" -> "https://github.com/shuwariafrica/world")
      val sourceLinks = documentationSourceLinks.value
      // rootdoc.md is now in the mdoc output directory
      val rootContent = processedDocsDir / "rootdoc.md"
      // logo is in the copied _assets directory
      val logo = processedDocsDir / "_assets" / "media" / "logo.svg"
      val footer = documentationFooter.value

      val baseOptions = Seq(
        "-project",
        "`world`",
        "-project-version",
        version.value,
        "-project-url",
        projectUrl,
        "-siteroot",
        siteRoot,
        "-author",
        "-groups",
        // Enable Inkuire type-based search engine
        "-Ygenerate-inkuire"
        // The snippet compiler stays off: enabling it requires sc:nocompile markers on all prose.
      )

      val rootContentOption = if (rootContent.exists()) {
        Seq("-doc-root-content", rootContent.getAbsolutePath)
      } else Seq.empty

      val logoOption = if (logo.exists()) {
        Seq("-project-logo", logo.getAbsolutePath)
      } else Seq.empty

      val footerOption = Seq("-project-footer", footer)

      val socialLinkOptions = socialLinks.flatMap { case (platform, url) =>
        Seq("-social-links", s"$platform::$url")
      }

      val sourceLinkOptions = Seq("-source-links", sourceLinks)

      baseOptions ++ rootContentOption ++ logoOption ++ footerOption ++
        socialLinkOptions ++ sourceLinkOptions
    },

    // Generate unified documentation task
    generateUnidoc := Def.uncached {
      val log = streams.value.log
      log.info("Generating unified API documentation with static site...")

      // This uses the ScalaUnidoc plugin
      val docDirs = (Compile / unidoc).value
      val mainDocDir = docDirs.headOption.getOrElse((ThisProject / target).value / "unidoc")

      // Assemble into this project's own scala-version-agnostic site directory
      val siteDir = documentationSite.value
      if (siteDir.exists()) IO.delete(siteDir)
      IO.copyDirectory(mainDocDir, siteDir)
      log.info(s"Copied unified documentation to: ${siteDir.getAbsolutePath}")

      // Emit the produced path to $GITHUB_OUTPUT so the release workflow does
      // not need to know sbt's per-axis target/out layout. No-op locally.
      sys.env.get("GITHUB_OUTPUT").foreach { ghOutput =>
        IO.append(new File(ghOutput), s"site_dir=${siteDir.getAbsolutePath}\n")
      }

      siteDir
    }
  )
end WorldUnidocPlugin
