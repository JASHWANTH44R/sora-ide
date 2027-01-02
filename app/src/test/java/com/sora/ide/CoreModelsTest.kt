package com.sora.ide

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CoreModelsTest {
    @Test
    fun parsesInitResultSuccessAndFailure() {
        val okJson = """
            {
              "ok": true,
              "core_version": "0.2.0",
              "app_version": "0.2.0",
              "android_sdk": 36,
              "linux_ready": true,
              "capabilities": {
                "abi": "arm64-v8a",
                "is_64bit": true,
                "ubuntu_arch": "arm64",
                "full_toolchain_supported": true,
                "unsupported_items": [],
                "summary": "arm64-v8a (64-bit)"
              }
            }
        """.trimIndent()
        val ok = NativeCore.parseInitResult(okJson)
        assertTrue(ok.ok)
        assertEquals("0.2.0", ok.coreVersion)
        assertTrue(ok.linuxReady)
        assertEquals("arm64", ok.capabilities?.ubuntuArch)

        val err = NativeCore.parseInitResult("""{"ok":false,"error":"init failed"}""")
        assertFalse(err.ok)
        assertEquals("init failed", err.error)
    }

    @Test
    fun parsesLinuxSnapshotWithChecksAndNetworkReport() {
        val json = """
            {
              "busy": false,
              "ready": true,
              "installed_archive": "ubuntu-base-24.04.5-base-arm64.tar.gz",
              "phase": "ready",
              "status_message": "Ubuntu 24.04 is ready.",
              "progress": 1.0,
              "bytes_downloaded": 29936675,
              "total_bytes": 29936675,
              "bytes_per_sec": 5000000,
              "files_extracted": 4200,
              "output": "ok",
              "error": null,
              "recovery_hint": null,
              "checks": [{"name":"Ubuntu release","passed":true,"detail":"Ubuntu 24.04.5 LTS"}],
              "network_report": {
                "all_ok": true,
                "items": [{"name":"CDN","url":"https://cdimage.ubuntu.com","ok":true,"latency_ms":120,"detail":"HTTP 200"}],
                "recovery_hint": null
              }
            }
        """.trimIndent()
        val snap = NativeCore.parseLinuxSnapshot(json)
        assertTrue(snap.ready)
        assertEquals(4200L, snap.filesExtracted)
        assertEquals(1, snap.checks.size)
        assertTrue(snap.checks[0].passed)
        assertEquals(true, snap.networkReport?.allOk)
    }

    @Test
    fun appSettingsRoundTripsJson() {
        val original = AppSettings(
            onboarded = true,
            themeMode = "dark",
            trueBlack = true,
            accent = "violet",
            corners = "round",
            textScale = 1.15f,
            animations = "reduced",
            predictiveBack = false,
            apkDialogStyle = "hero",
            terminalFontSp = 16,
            terminalScheme = "dracula",
            fastProot = true,
        )
        val restored = AppSettings.fromJson(original.toJson())
        assertEquals(original, restored)
    }

    @Test
    fun formatsBytesReadable() {
        assertEquals("512 B", ShareUtils.formatBytes(512))
        assertEquals("2.0 KB", ShareUtils.formatBytes(2048))
        assertEquals("1.5 MB", ShareUtils.formatBytes((1.5 * 1024 * 1024).toLong()))
    }

    @Test
    fun parsesToolchainCatalogAndCompatibility() {
        val catalogJson = """
            {
              "agp_bands": ["8.11-8.13", "9.x"],
              "tools": [{
                "id": "jdk",
                "name": "JDK",
                "description": "Temurin",
                "step_order": 1,
                "requires_ubuntu": true,
                "requires_aarch64": true,
                "default_version": "21",
                "versions": [{
                  "version": "21",
                  "label": "JDK 21",
                  "recommended": true,
                  "size_bytes": 206031041,
                  "source_kind": "adoptium_api",
                  "archive_format": "tar_gz",
                  "url": "https://api.adoptium.net/",
                  "checksum_algo": "sha256",
                  "note": null
                }]
              }]
            }
        """.trimIndent()
        val cat = NativeCore.parseToolchainCatalog(catalogJson)
        assertEquals(2, cat.agpBands.size)
        assertEquals("jdk", cat.tools[0].id)
        assertTrue(cat.tools[0].versions[0].recommended)

        val compat = NativeCore.parseCompatibility(
            """{"blocked":true,"issues":[{"severity":"block","title":"Conflict","detail":"Upgrade JDK"}]}""",
        )
        assertTrue(compat.blocked)
        assertEquals("Conflict", compat.issues[0].title)
    }

    @Test
    fun parsesToolchainSnapshotWithLspResult() {
        val snap = NativeCore.parseToolchainSnapshot(
            """
            {
              "busy": false,
              "active_tool_id": null,
              "active_version": null,
              "queue_done": 1,
              "queue_total": 1,
              "phase": "completed",
              "status_message": "Done",
              "progress": 1.0,
              "bytes_downloaded": 100,
              "total_bytes": 100,
              "bytes_per_sec": 50,
              "files_extracted": 42,
              "error": null,
              "recovery_hint": null,
              "output": "ok",
              "manifest": {
                "installed": {
                  "jdk": {"tool_id":"jdk","version":"21","install_dir":"/a","home_dir":"/a/h","files_extracted":42,"size_bytes":100,"installed_at_ms":1}
                },
                "skipped": ["ndk"],
                "selected": {"jdk": "21"},
                "target_agp": "8.11-8.13"
              },
              "last_lsp_test": {"tool_id":"lsp_clangd","version":"ubuntu-apt","ok":true,"latency_ms":90,"output":"clangd 18"}
            }
            """.trimIndent(),
        )
        assertEquals("21", snap.manifest.installed["jdk"]?.version)
        assertTrue(snap.manifest.skipped.contains("ndk"))
        assertEquals(true, snap.lastLspTest?.ok)
    }

    @Test
    fun editorSettingsRoundTripsJson() {
        val orig = EditorSettings(theme = "dracula", fontFamily = "serif", fontSizeSp = 16, lineHeight = 1.5f, wordWrap = true, tabWidth = 2, actionBarItems = listOf("undo", "format"))
        assertEquals(orig, EditorSettings.fromJson(orig.toJson()))
    }

    @Test
    fun parsesFileReadAndConflictWriteResults() {
        val read = NativeCore.parseFileRead("""{"ok":true,"path":"/a.kt","content":"fun x(){}","sha256":"abc","modified_ms":1,"language_id":"kotlin","is_image":false,"is_binary":false,"is_too_large":false,"error":null}""")
        assertTrue(read.ok)
        assertEquals("kotlin", read.languageId)
        val conflict = NativeCore.parseFileWrite("""{"ok":false,"conflict":"modified","disk_sha256":"def","disk_content":"new","new_sha256":null,"modified_ms":2,"error":"changed"}""")
        assertFalse(conflict.ok)
        assertEquals("modified", conflict.conflict)
    }

    @Test
    fun parsesBuildStateSnapshotWithProblemsAndArtifact() {
        val snap = NativeCore.parseBuildSnapshot(
            """
            {
              "busy": false,
              "done": true,
              "ok": true,
              "project_id": "demo",
              "command": "assembleDebug",
              "rebuild": false,
              "exit_code": 0,
              "elapsed_ms": 14200,
              "status_message": "Build succeeded",
              "error": null,
              "recovery_hint": null,
              "raw_output": "> Task :app:compileDebugKotlin",
              "stages": [{"id":"compile","label":"Compile","status":"done","elapsed_ms":8100,"tasks_ran":1,"tasks_up_to_date":2,"tasks_cached":0}],
              "ran_total": 1,
              "up_to_date_total": 2,
              "cached_total": 0,
              "problems": [{"severity":"warn","file":"/p/Main.kt","line":12,"col":5,"message":"Unused var","source":"kotlin"}],
              "artifact": {"path":"/p/app-debug.apk","file_name":"app-debug.apk","kind":"apk","size_bytes":1024,"build_time_ms":14200,"sha256":"abcd","signatures":["v1 (JAR)","v2/v3"]},
              "tasks_loading": false,
              "tasks_error": null,
              "all_tasks": [{"name":"assembleDebug","group":"Build","description":"Assemble debug APK"}]
            }
            """.trimIndent(),
        )
        assertTrue(snap.ok)
        assertEquals(0, snap.exitCode)
        assertEquals("compile", snap.stages[0].id)
        assertEquals(12, snap.problems[0].line)
        assertEquals("app-debug.apk", snap.artifact?.fileName)
        assertEquals(2, snap.artifact?.signatures?.size)
        assertEquals("assembleDebug", snap.allTasks[0].name)

        val settings = AppSettings(gradleWarmup = false, gradleConfigCache = true, skipReleaseLint = false, kotlinInProcess = true)
        assertEquals(settings, AppSettings.fromJson(settings.toJson()))
    }

    @Test
    fun parsesSigningAndGitPayloads() {
        val ks = NativeCore.parseKeystore(
            JSONObject(
                """
                {
                  "id": "ks_1",
                  "alias": "release",
                  "file_path": "/files/signing/release.jks",
                  "owner_dn": "CN=Sora Dev, C=IN",
                  "country_code": "IN",
                  "algorithm": "RSA",
                  "key_size": 2048,
                  "validity_years": 25,
                  "created_at_ms": 1700000000000,
                  "sha1_fp": "AA:BB",
                  "sha256_fp": "CC:DD",
                  "md5_fp": "EE:FF",
                  "valid_until": "2051-01-01",
                  "v1_enabled": true,
                  "v2_enabled": true,
                  "v3_enabled": true,
                  "v4_enabled": false
                }
                """.trimIndent(),
            ),
        )
        assertEquals("ks_1", ks.id)
        assertEquals("release", ks.alias)
        assertEquals(2048, ks.keySize)
        assertTrue(ks.v2Enabled)
        assertFalse(ks.v4Enabled)
        assertEquals("CC:DD", ks.sha256Fp)

        val ver = NativeCore.parseApkVerification(
            """{"ok":true,"apk_path":"/p/app-release.apk","v1_ok":false,"v2_ok":true,"v3_ok":true,"v4_ok":false,"signer_sha256":"CC:DD","output":"Verified","used_apksigner":true}""",
        )
        assertTrue(ver.ok)
        assertTrue(ver.v2Ok)
        assertFalse(ver.v1Ok)
        assertTrue(ver.usedApksigner)

        val git = NativeCore.parseGitStatus(
            """
            {
              "is_repo": true,
              "branch": "main",
              "branches": ["main", "feat/ui"],
              "remote_url": "https://github.com/example/app.git",
              "author_name": "Dev",
              "author_email": "dev@example.com",
              "changes": [{"path":"app/Main.kt","status":"M","staged":true,"untracked":false}],
              "commits": [{"hash":"abc123456","short_hash":"abc1234","author":"Dev","date_rel":"2 minutes ago","message":"Initial"}]
            }
            """.trimIndent(),
        )
        assertTrue(git.isRepo)
        assertEquals("main", git.branch)
        assertEquals(2, git.branches.size)
        assertEquals("M", git.changes[0].status)
        assertTrue(git.changes[0].staged)
        assertEquals("abc1234", git.commits[0].shortHash)
        assertEquals("2 minutes ago", git.commits[0].dateRel)
    }

    @Test
    fun parsesPhase7PayloadsAndEditorLspSettings() {
        val sr = NativeCore.parseSearchReplacePreview(
            """{"ok":true,"total_matches":2,"files_matched":1,"truncated":false,"files":[{"rel_path":"app/Main.kt","match_count":2,"lines":[{"line":3,"before":"old_1","after":"new_1","match_count":1}]}]}""",
        )
        assertTrue(sr.ok)
        assertEquals(2, sr.totalMatches)
        assertEquals("new_1", sr.files[0].lines[0].after)

        val pv = NativeCore.parsePreviewResult(
            """{"ok":true,"mode":"xml","is_approximate":false,"root":{"tag":"LinearLayout","short_tag":"LinearLayout","kind":"container_v","line":1,"width":"match_parent","height":"match_parent","padding_dp":12,"children":[{"tag":"TextView","short_tag":"TextView","kind":"text","line":4,"id":"lbl","text":"Hi","width":"wrap_content","height":"wrap_content","padding_dp":0,"children":[]}]},"design_json":"{}","rendered_html":""}""",
        )
        assertTrue(pv.ok)
        assertEquals("lbl", pv.root?.children?.get(0)?.id)
        assertEquals(4, pv.root?.children?.get(0)?.line)

        val deps = NativeCore.parseDepsList(
            """[{"id":"a:b:app/build.gradle.kts","file_rel":"app/build.gradle.kts","line":12,"group":"a","artifact":"b","version":"1.0.0","latest_stable":"1.2.0","update_available":true,"source":"google"}]""",
        )
        assertTrue(deps[0].updateAvailable)
        assertEquals("1.2.0", deps[0].latestStable)

        val lsp = NativeCore.parseLspStatus(
            """{"running":true,"language_id":"kotlin","server_name":"kotlin-language-server","project_path":"/p","message":"connected","diagnostics":[{"file":"/p/A.kt","line":7,"col":2,"severity":"error","message":"Bad","source":"kls"}]}""",
        )
        assertTrue(lsp.running)
        assertEquals(7, lsp.diagnostics[0].line)

        val ed = EditorSettings(lspEnabled = true, customSnippetsJson = """[{"prefix":"hi","label":"Hi","body":"hello $0","language":"kotlin"}]""")
        assertEquals(ed, EditorSettings.fromJson(ed.toJson()))
    }

    @Test
    fun parsesPhase8StorageSyncPayloads() {
        val raw = """{
            "phone_folder":"/storage/emulated/0/SoraIDE-Projects",
            "workspace_root":"/data/user/0/com.sora.ide/files/projects",
            "phone_folder_exists":true,
            "last_sync_ms":1700000000000,
            "last_summary":{"ok":true,"timestamp_ms":1700000000000,"copied_to_phone":3,"copied_to_app":1,"updated_on_phone":2,"updated_on_app":0,"deleted_on_phone":0,"deleted_on_app":0,"imported_projects":1,"conflicts_found":1,"deletions_held":2,"mass_delete_prompt":true,"skipped_external":1,"errors":[]},
            "project_count_app":2,
            "project_count_phone":2,
            "external_only_projects":["ExtApp"],
            "conflicts":[{"id":"c_abc","project_id":"demo","project_name":"Demo","rel_path":"src/Main.kt","kind":"both_modified","app_state":"file","phone_state":"file","app_size":120,"phone_size":140,"app_modified_ms":10,"phone_modified_ms":20,"app_sha256":"aaa","phone_sha256":"bbb","detected_at_ms":30}],
            "pending_deletions":[{"project_id":"demo","project_name":"Demo","rel_path":"old.txt","target_side":"app","is_dir":false,"size_bytes":42}],
            "excluded_patterns":[".soraide",".git","build"],
            "last_error":null
        }"""
        val st = NativeCore.parseSyncStatus(raw)
        assertTrue(st.phoneFolderExists)
        assertEquals(2, st.projectCountApp)
        assertEquals(listOf("ExtApp"), st.externalOnlyProjects)
        assertEquals(true, st.lastSummary?.massDeletePrompt)
        assertEquals(1, st.conflicts.size)
        assertEquals("both_modified", st.conflicts[0].kind)
        assertEquals(1, st.pendingDeletions.size)
        assertEquals("app", st.pendingDeletions[0].targetSide)
        assertEquals(null, st.lastError)

        val detail = NativeCore.parseConflictDetail(
            """{"conflict":{"id":"c_abc","project_id":"demo","project_name":"Demo","rel_path":"src/Main.kt","kind":"file_vs_folder","app_state":"file","phone_state":"dir","app_size":12,"phone_size":0,"app_modified_ms":1,"phone_modified_ms":2},"diff":"@@ -1 +1 @@\n-a\n+b","app_preview":"a","phone_preview":"(Folder on phone side)","is_binary":false}""",
        )
        assertEquals("file_vs_folder", detail.conflict.kind)
        assertEquals("dir", detail.conflict.phoneState)
        assertTrue(detail.diff.contains("+b"))
    }

    @Test
    fun parsesPhase9AgentPayloads() {
        val providers = AgentParsers.parseProviders(
            """[{"id":"anthropic","name":"Anthropic","protocol":"anthropic","default_base_url":"https://api.anthropic.com","requires_key":true,"models":[{"id":"claude-sonnet-4-20250514","label":"Claude Sonnet 4","context_window":200000,"supports_images":true,"supports_reasoning":true}]}]""",
        )
        assertEquals("anthropic", providers[0].id)
        assertTrue(providers[0].models[0].supportsImages)

        val settings = AgentParsers.parseSettings(
            """{"provider_id":"openai","protocol":"openai","base_url":"https://api.openai.com/v1","model_id":"gpt-4.1","context_window":128000,"max_tokens":4096,"reasoning_level":"medium","auto_compact_pct":80,"input_price_per_m":2.5,"output_price_per_m":10.0,"run_commands_without_asking":false,"delete_without_asking":false,"saved_permissions":[{"id":"p1","action":"run_command","pattern":"gradle","created_at_ms":1}]}""",
        )
        assertEquals(false, settings.runCommandsWithoutAsking)
        assertEquals(false, settings.deleteWithoutAsking)
        assertEquals("p1", settings.savedPermissions[0].id)
        assertEquals(settings.providerId, AgentParsers.parseSettings(settings.toJson()).providerId)

        val changes = AgentParsers.parseChanges(
            """[{"id":"c1","rel_path":"Main.kt","old_rel_path":null,"op":"edit","before_exists":true,"after_exists":true,"diff":"@@ -1,1 +1,1 @@\n-old\n+new","hunks":[{"index":0,"header":"@@ -1,1 +1,1 @@","old_start":1,"old_count":1,"new_start":1,"new_count":1,"lines":["-old","+new"],"status":"pending"}],"status":"pending","timestamp_ms":99}]""",
        )
        assertEquals(1, changes[0].hunks.size)
        assertEquals("pending", changes[0].hunks[0].status)

        val zipPrev = AgentParsers.parseSkillZipPreview(
            """{"ok":true,"skill_name":"my-skill","files":["SKILL.md"],"skill_md_preview":"# Skill","warnings":["Review SKILL.md"],"error":null}""",
        )
        assertTrue(zipPrev.ok)
        assertEquals("my-skill", zipPrev.skillName)
    }
}

