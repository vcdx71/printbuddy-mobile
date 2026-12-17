package tech.printbuddy.mobile.phone.data

import okio.ByteString.Companion.encodeUtf8
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import tech.printbuddy.mobile.phone.data.model.AmsType
import tech.printbuddy.mobile.phone.data.model.BedJogSupport
import tech.printbuddy.mobile.phone.data.model.ColorNameCatalog
import tech.printbuddy.mobile.phone.data.model.FilamentComparison
import tech.printbuddy.mobile.phone.data.model.FilamentMapping
import tech.printbuddy.mobile.phone.data.model.FilamentMatch
import tech.printbuddy.mobile.phone.data.model.FilamentRequirement
import tech.printbuddy.mobile.phone.data.model.FolderCreateUpdate
import tech.printbuddy.mobile.phone.data.model.HmsActions
import tech.printbuddy.mobile.phone.data.model.HmsError
import tech.printbuddy.mobile.phone.data.model.LoadedFilament
import tech.printbuddy.mobile.phone.data.model.LoginResult
import tech.printbuddy.mobile.phone.data.model.Printer
import tech.printbuddy.mobile.phone.data.model.PrinterBucket
import tech.printbuddy.mobile.phone.data.model.PrinterCreateUpdate
import tech.printbuddy.mobile.phone.data.model.PrinterHaSelectState
import tech.printbuddy.mobile.phone.data.model.PrinterProvider
import tech.printbuddy.mobile.phone.data.model.PrinterStatus
import tech.printbuddy.mobile.phone.data.model.QueueItem
import tech.printbuddy.mobile.phone.data.model.QueueItemStatusKind
import tech.printbuddy.mobile.phone.data.model.QueueRemoval
import tech.printbuddy.mobile.phone.data.model.ServerFlavor
import tech.printbuddy.mobile.phone.data.model.SpoolCreateUpdate
import tech.printbuddy.mobile.phone.data.model.TwoFactorMethod
import tech.printbuddy.mobile.phone.data.model.addressOfUrl
import tech.printbuddy.mobile.phone.data.model.classifyPrinter
import tech.printbuddy.mobile.phone.data.model.hmsIsNotifiable
import tech.printbuddy.mobile.phone.data.model.queueRemovalFor
import tech.printbuddy.mobile.phone.data.net.WatchWireCodec
import tech.printbuddy.mobile.phone.data.store.AuthMode
import tech.printbuddy.mobile.phone.data.store.ClientCertConfig
import tech.printbuddy.mobile.phone.data.store.CurrentUser
import tech.printbuddy.mobile.phone.data.store.CustomCaConfig
import tech.printbuddy.mobile.phone.data.store.EdgeAccessConfig
import tech.printbuddy.mobile.phone.data.store.Permissions
import tech.printbuddy.mobile.phone.data.store.ServerProfile
import tech.printbuddy.mobile.phone.data.store.StoredCredentials
import tech.printbuddy.mobile.phone.data.store.WatchConfig
import tech.printbuddy.mobile.phone.data.store.WatchConfigCodec
import tech.printbuddy.mobile.phone.data.store.WatchThemeConfig

class ModelsAndConfigTest {

    // --- Printer secrets, apiUrlDisplay, hasCamera, traits ---

    @Test
    fun printer_excludesSecretsAndStripsApiUrlCredentials() {
        val printer = Printer.fromMap(
            mapOf(
                "id" to 7,
                "name" to "Voron",
                "provider" to "klipper",
                "access_code" to "12345678",
                "auth_token" to "tok_super_secret",
                "external_camera_enabled" to true,
                "external_camera_url" to "rtsp://camuser:campass@10.0.0.5/stream",
                "api_url" to "http://admin:p@ss@10.0.0.6:7125/printer/info",
                "custom_image_filename" to "voron.png",
            ),
        )
        assertNotNull(printer)
        printer!!
        assertEquals(PrinterProvider.KLIPPER, printer.provider)
        assertTrue(printer.hasExternalCamera)
        assertTrue(printer.hasCustomImage)
        assertEquals("10.0.0.6:7125", printer.apiUrlDisplay)

        assertFalse("access_code" in printer.servedKeys)
        assertFalse("auth_token" in printer.servedKeys)
        assertFalse("external_camera_url" in printer.servedKeys)
        assertTrue("name" in printer.servedKeys)

        val dumped = printer.toString()
        for (secret in listOf("12345678", "tok_super_secret", "camuser", "campass", "p@ss")) {
            assertFalse("Printer.toString leaked $secret", secret in dumped)
        }

        val fieldNames = Printer::class.java.declaredFields.map { it.name.lowercase() }.toSet()
        assertFalse("accesscode" in fieldNames)
        assertFalse("authtoken" in fieldNames)
        assertFalse("externalcameraurl" in fieldNames)
        assertFalse("apiurl" in fieldNames)

        val blankCam = Printer.fromMap(
            mapOf(
                "id" to 8,
                "name" to "BlankCam",
                "external_camera_enabled" to true,
                "external_camera_url" to "   ",
            ),
        )!!
        assertFalse(blankCam.hasExternalCamera)

        val disabledCam = Printer.fromMap(
            mapOf(
                "id" to 9,
                "name" to "DisabledCam",
                "external_camera_enabled" to false,
                "external_camera_url" to "http://10.0.0.9/cam",
            ),
        )!!
        assertFalse(disabledCam.hasExternalCamera)

        assertNull(addressOfUrl(null))
        assertNull(addressOfUrl("   "))
        assertEquals("10.0.0.7:7125", addressOfUrl("10.0.0.7:7125/foo"))
        assertEquals("pb.example.com", addressOfUrl("https://u:p@pb.example.com?x=1#y"))

        val writeDto = PrinterCreateUpdate(
            name = "New",
            provider = PrinterProvider.KLIPPER,
            accessCode = "ac_secret",
            authToken = "at_secret",
            apiUrl = "http://u:url_secret@10.0.0.8:7125",
            externalCameraUrl = "http://u:cam_secret@10.0.0.8/mjpeg",
        ).toString()
        for (secret in listOf("ac_secret", "at_secret", "url_secret", "cam_secret")) {
            assertFalse("PrinterCreateUpdate.toString leaked $secret", secret in writeDto)
        }
    }

    @Test
    fun printer_hasCameraAndTraitsAcrossProviders() {
        val bambu = Printer(id = 1, name = "X1C", provider = PrinterProvider.BAMBU)
        assertTrue(bambu.hasCamera(null))
        assertTrue(bambu.hasCamera(false))
        assertTrue(bambu.hasCamera(true))
        assertTrue(bambu.traits().canSetSpeed)
        assertTrue(bambu.traits().canDeleteFiles)
        assertTrue(bambu.traits().canSetFanOf("aux"))
        assertTrue(bambu.traits(PrinterStatus(id = 1, chamberLightSupported = null)).hasChamberLight)
        assertFalse(bambu.traits(PrinterStatus(id = 1, chamberLightSupported = false)).hasChamberLight)

        val klipper = Printer(id = 2, name = "Klipper", provider = PrinterProvider.KLIPPER)
        assertFalse(klipper.hasCamera(true))
        assertFalse(klipper.hasCamera(false))
        assertTrue(klipper.copy(hasExternalCamera = true).hasCamera(false))
        assertFalse(klipper.traits().canSetSpeed)
        assertFalse(klipper.traits().canDeleteFiles)
        assertTrue(klipper.traits().canSetFanOf("part"))
        assertFalse(klipper.traits().canSetFanOf("aux"))
        assertFalse(klipper.traits(PrinterStatus(id = 2, chamberLightSupported = null)).hasChamberLight)
        assertTrue(klipper.traits(PrinterStatus(id = 2, chamberLightSupported = true)).hasChamberLight)

        val elegoo = Printer(id = 3, name = "Elegoo", provider = PrinterProvider.ELEGOO_SDCP)
        assertTrue(elegoo.hasCamera(true))
        assertFalse(elegoo.hasCamera(false))
        assertFalse(elegoo.hasCamera(null))
        assertTrue(elegoo.copy(hasExternalCamera = true).hasCamera(false))
        assertFalse(elegoo.traits().canSendGcode)
        assertFalse(elegoo.traits().canJogBed)

        val unknown = PrinterProvider.fromWire("  Custom_FW  ")
        assertFalse(unknown.known)
        assertEquals("custom_fw", unknown.id)
        val unknownPrinter = Printer(id = 4, name = "Mystery", provider = unknown)
        assertFalse(unknownPrinter.hasCamera(true))
        assertFalse(unknownPrinter.traits().canSendGcode)
        assertFalse(unknownPrinter.traits().canSetSpeed)

        assertEquals(PrinterProvider.BAMBU, PrinterProvider.fromWire(null))
        assertEquals(PrinterProvider.BAMBU, PrinterProvider.fromWire("   "))
    }

    // --- PrinterStatus, classifyPrinter, HmsError, HmsActions ---

    @Test
    fun printerStatus_mergeOfflineClearAndPlateGate() {
        val base = PrinterStatus.fromMap(
            mapOf(
                "id" to 1,
                "connected" to true,
                "state" to "RUNNING",
                "gcode_file" to "benchy.3mf",
                "progress" to 42.5,
                "remaining_time" to 30,
                "cover_url" to "/api/v1/printers/1/cover",
                "airduct_mode" to 1,
                "awaiting_plate_clear" to true,
                "next_pause" to mapOf("layer" to 50, "minutes" to 12),
                "temperatures" to mapOf(
                    "nozzle" to 210.0,
                    "nozzle_target" to 215.0,
                    "bed" to 60.0,
                    "bed_heating" to true,
                    "chamber_target_set_time" to 1_700_000_000L,
                ),
                "ams" to listOf(
                    mapOf(
                        "id" to 0,
                        "humidity" to 45,
                        "dry_zone_slots" to listOf(0, 1),
                        "tray" to listOf(
                            mapOf("id" to 0, "tray_type" to "PLA", "tray_color" to "FF0000FF"),
                        ),
                    ),
                ),
            ),
        )
        assertEquals(2, base.temperatures.size)
        assertFalse("bed_heating" in base.temperatures)
        assertFalse("chamber_target_set_time" in base.temperatures)
        assertEquals(210.0, base.nozzleTemp!!, 0.001)
        assertEquals(215.0, base.nozzleTarget!!, 0.001)
        assertEquals(listOf(0, 1), base.ams[0].dryerSlots)
        assertEquals(1, base.ams[0].trays.size)

        // Partial WS update: inherits omitted fields, overlays temperatures, clears nextPause.
        val wsDelta = PrinterStatus.fromMap(
            mapOf(
                "id" to 1,
                "progress" to 55.0,
                "temperatures" to mapOf("nozzle" to 212.0),
            ),
        )
        val merged = wsDelta.mergedWith(base)
        assertTrue(merged.connected)
        assertEquals(1, merged.airductMode)
        assertEquals("/api/v1/printers/1/cover", merged.coverUrl)
        assertEquals(1, merged.ams.size)
        assertEquals(55.0, merged.progress!!, 0.001)
        assertEquals(212.0, merged.nozzleTemp!!, 0.001)
        assertEquals(215.0, merged.nozzleTarget!!, 0.001)
        assertEquals(60.0, merged.bedTemp!!, 0.001)
        assertNull(merged.nextPause)
        assertEquals(55.0, (merged.rawMap?.get("progress") as Number).toDouble(), 0.001)

        // Job change without cover_url drops the previous print's cover.
        val nextJob = PrinterStatus.fromMap(
            mapOf("id" to 1, "gcode_file" to "auto_cali.gcode"),
        ).mergedWith(merged)
        assertNull(nextJob.coverUrl)

        // Offline frame clears stale telemetry while retaining AMS and awaitingPlateClear.
        val offline = PrinterStatus.fromMap(
            mapOf(
                "id" to 1,
                "connected" to false,
                "state" to "RUNNING",
                "progress" to 80.0,
                "temperatures" to mapOf("nozzle" to 200.0),
            ),
        ).mergedWith(merged)
        assertFalse(offline.connected)
        assertNull(offline.state)
        assertNull(offline.gcodeFile)
        assertNull(offline.progress)
        assertNull(offline.coverUrl)
        assertNull(offline.airductMode)
        assertTrue(offline.temperatures.isEmpty())
        assertTrue(offline.targets.isEmpty())
        assertEquals(1, offline.ams.size)
        assertTrue(offline.awaitingPlateClear)

        val cleared = offline.plateGateCleared()
        assertFalse(cleared.awaitingPlateClear)
        assertEquals(false, cleared.awaitingPlateClearReported)
        assertEquals(false, cleared.rawMap?.get("awaiting_plate_clear"))
    }

    @Test
    fun classifyPrinter_coversAllBuckets() {
        assertEquals(PrinterBucket.OFFLINE, classifyPrinter(null))
        assertEquals(PrinterBucket.OFFLINE, classifyPrinter(PrinterStatus(id = 1, connected = false, state = "RUNNING")))
        assertEquals(PrinterBucket.PRINTING, classifyPrinter(PrinterStatus(id = 1, connected = true, state = "RUNNING")))
        assertEquals(PrinterBucket.PRINTING, classifyPrinter(PrinterStatus(id = 1, connected = true, state = "PREPARE")))
        assertEquals(PrinterBucket.PAUSED, classifyPrinter(PrinterStatus(id = 1, connected = true, state = "PAUSE")))
        assertEquals(PrinterBucket.PAUSED, classifyPrinter(PrinterStatus(id = 1, connected = true, state = "PAUSED")))
        assertEquals(PrinterBucket.FINISHED, classifyPrinter(PrinterStatus(id = 1, connected = true, state = "FINISH")))
        assertEquals(PrinterBucket.FINISHED, classifyPrinter(PrinterStatus(id = 1, connected = true, state = "FAILED")))
        assertEquals(PrinterBucket.IDLE, classifyPrinter(PrinterStatus(id = 1, connected = true, state = "IDLE")))

        val withSilentHms = PrinterStatus(
            id = 1,
            connected = true,
            state = "RUNNING",
            hmsErrors = listOf(HmsError(code = "0x00010001")),
        )
        assertEquals(PrinterBucket.PRINTING, classifyPrinter(withSilentHms))

        val withDisplayableHms = PrinterStatus(
            id = 1,
            connected = true,
            state = "RUNNING",
            hmsErrors = listOf(HmsError(code = "0x00010001", message = "Filament tangled")),
        )
        assertEquals(PrinterBucket.ERROR, classifyPrinter(withDisplayableHms))
    }

    @Test
    fun hmsError_derivesLevelFromCodeAndFiltersActions() {
        // Numeric code is hex-prefixed; level comes from code, ignoring server severity.
        val numeric = HmsError.fromMap(mapOf("code" to 0x00020001, "severity" to "fatal"))
        assertEquals("0x20001", numeric.code)
        assertTrue(numeric.isHmsChannel)
        assertEquals(2, numeric.level)

        val hms1 = HmsError.fromMap(mapOf("code" to "0x00010005", "full_code" to "0500010000010005"))
        assertEquals(1, hms1.level)
        assertTrue(hms1.isHmsChannel)

        val hms3 = HmsError.fromMap(
            mapOf("code" to "0x00030001", "full_code" to "0500010000030001", "message" to "Notice"),
        )
        assertEquals(3, hms3.level)
        assertFalse(hmsIsNotifiable(hms3, null))
        assertTrue(hmsIsNotifiable(hms3.copy(actions = listOf("OK_BUTTON")), null))

        assertEquals(4, HmsError(code = "0x00040001").level)
        assertNull(HmsError(code = "0x00050001").level)
        assertNull(HmsError(code = "0x00000001", fullCode = "0500010000000001").level)

        // 8-char print_error channel.
        assertEquals(1, HmsError(code = "0x4001", fullCode = "05004001").level)
        assertEquals(2, HmsError(code = "0x8002", fullCode = "05008002").level)
        assertEquals(3, HmsError(code = "0xC003", fullCode = "0500C003").level)
        assertNull(HmsError(code = "0x2001", fullCode = "05002001").level)

        val echo = HmsError(attr = 0x03000000L, code = "0x0001400C")
        assertTrue(echo.isUserActionEcho)

        assertEquals(25, HmsActions.effective.size)
        assertTrue("RESUME_PRINTING_PROBELM_SOLVED" in HmsActions.effective)
        assertEquals(
            listOf("RESUME_PRINTING_PROBELM_SOLVED", "STOP_PRINTING"),
            HmsActions.renderable(
                listOf(
                    "CHECK_ASSISTANT",
                    "RESUME_PRINTING_PROBELM_SOLVED",
                    "JUMP_TO_LIVEVIEW",
                    "RESUME_PRINTING_PROBELM_SOLVED",
                    "CANCLE",
                    "STOP_PRINTING",
                ),
            ),
        )
        assertTrue(HmsActions.requiresConfirmation("STOP_PRINTING"))
        assertFalse(HmsActions.requiresConfirmation("RESUME_PRINTING"))
        assertTrue(HmsActions.isResume("RESUME_PRINTING_PROBELM_SOLVED"))
        assertNotNull(HmsActions.labelOrNull("RESUME_PRINTING_PROBELM_SOLVED"))
        assertNull(HmsActions.labelOrNull("UNKNOWN_ACTION"))
    }

    // --- FilamentMapping ---

    @Test
    fun filamentMapping_slotAddressingMatchingAndHelpers() {
        assertEquals(0, FilamentMapping.globalTrayId(0, 0))
        assertEquals(7, FilamentMapping.globalTrayId(1, 3))
        assertEquals(128, FilamentMapping.globalTrayId(128, 0, isHt = true))
        assertEquals(130, FilamentMapping.globalTrayId(130, 0, amsType = AmsType.N3S))
        assertEquals(26, FilamentMapping.globalTrayId(6, 2, amsType = AmsType.AMS_LITE_MIXED))
        assertEquals(28, FilamentMapping.globalTrayId(32, 0))
        assertEquals(36, FilamentMapping.globalTrayId(32, 8, amsType = AmsType.ZMULTI_A))
        assertEquals(37, FilamentMapping.globalTrayId(33, 0))
        assertEquals(43, FilamentMapping.globalTrayId(33, 6, amsType = AmsType.ZMULTI_B))
        assertEquals(254, FilamentMapping.globalTrayId(255, 0))
        assertEquals(255, FilamentMapping.globalTrayId(255, 1))
        assertEquals(247, FilamentMapping.globalTrayId(255, 2))

        fun loaded(amsId: Int, trayId: Int, global: Int, isHt: Boolean = false, isExt: Boolean = false) =
            LoadedFilament("PLA", "#FFFFFF", amsId, trayId, isHt, isExt, global)

        assertEquals("A2", FilamentMapping.slotLabel(loaded(0, 1, 1)))
        assertEquals("HT-B", FilamentMapping.slotLabel(loaded(129, 0, 129, isHt = true)))
        assertEquals("3H-7", FilamentMapping.slotLabel(loaded(32, 6, 34)))
        assertEquals("3P-5", FilamentMapping.slotLabel(loaded(33, 4, 41)))
        assertEquals("Ext-L", FilamentMapping.slotLabel(loaded(255, 0, 254, isExt = true)))
        assertEquals("Ext-R", FilamentMapping.slotLabel(loaded(255, 1, 255, isExt = true)))
        assertEquals("Ext-1", FilamentMapping.slotLabel(loaded(255, 1, 255, isExt = true), isRackPrinter = true))
        assertEquals("Ext-9", FilamentMapping.slotLabel(loaded(255, 2, 247, isExt = true)))

        val reqs = listOf(
            FilamentRequirement(slotId = 1, type = "PLA", color = "#FF0000", usedInPlate = true),
            FilamentRequirement(slotId = 2, type = "PLA", color = "#00FF00", usedInPlate = false),
            FilamentRequirement(slotId = 3, type = "PETG", color = "#0000FF", usedInPlate = true),
            FilamentRequirement(slotId = 4, type = "ABS", color = "#FFFFFF", usedInPlate = true),
        )
        val trays = listOf(
            LoadedFilament("PLA", "#FF0000", 0, 0, false, false, 0),
            LoadedFilament("PLA", "#FF0000", 0, 1, false, false, 1),
            LoadedFilament("PETG", "#0000FF", 0, 2, false, false, 2, blocked = true),
            LoadedFilament("PETG", "#1020EE", 0, 3, false, false, 3),
        )
        val auto: List<FilamentComparison> = FilamentMapping.compare(
            requirements = reqs,
            loaded = trays,
            manual = emptyMap(),
            inventoryGrams = mapOf(0 to 800.0, 1 to 200.0),
            preferLowest = true,
        )
        assertEquals(3, auto.size)
        assertEquals(1, auto[0].loaded?.globalTrayId)
        assertEquals(FilamentMatch.MATCH, auto[0].status)
        assertFalse(auto[0].isManual)
        assertEquals(3, auto[1].loaded?.globalTrayId)
        assertEquals(FilamentMatch.TYPE_ONLY, auto[1].status)
        assertNull(auto[2].loaded)
        assertEquals(FilamentMatch.MISMATCH, auto[2].status)
        assertEquals(listOf(1, -1, 3, -1), FilamentMapping.buildAmsMapping(auto))

        val manual = FilamentMapping.compare(
            requirements = reqs,
            loaded = trays,
            manual = mapOf(3 to 2),
            inventoryGrams = emptyMap(),
            preferLowest = false,
        )
        assertEquals(2, manual[1].loaded?.globalTrayId)
        assertEquals(FilamentMatch.MATCH, manual[1].status)
        assertTrue(manual[1].isManual)

        assertTrue(FilamentMapping.isGcodeCompatible("X1C", "X1C"))
        assertTrue(FilamentMapping.isGcodeCompatible("Bambu Lab X1 Carbon", "C12"))
        assertTrue(FilamentMapping.isGcodeCompatible("N1", "A1 Mini"))
        assertFalse(FilamentMapping.isGcodeCompatible("A1 Mini", "P1S"))
        assertTrue(FilamentMapping.isGcodeCompatible(null, "P1S"))
        assertTrue(FilamentMapping.isGcodeCompatible("P1S", "  "))

        assertEquals("FF00AAFF", FilamentMapping.normalizeRgba8("#ff00aa"))
        assertEquals("00FF11FF", FilamentMapping.normalizeRgba8("00ff11"))
        assertEquals("00FF1180", FilamentMapping.normalizeRgba8("#00ff1180"))
        assertNull(FilamentMapping.normalizeRgba8("12345"))
        assertNull(FilamentMapping.normalizeRgba8("#GGGGGG"))
        assertNull(FilamentMapping.normalizeRgba8(null))
    }

    // --- WatchConfigCodec ---

    @Test
    fun watchConfigCodec_roundTripScopingAndClearing() {
        val profile = ServerProfile("https://pb.example.com", AuthMode.JWT, "Home")
        val config = WatchConfig(
            profile = profile,
            apiKey = "should_be_omitted_in_jwt_mode",
            jwt = "jwt_secret_tok",
            username = "mike",
            password = "pw_secret",
            theme = WatchThemeConfig(accentSeed = 0xFF2E7DD7.toInt(), accentVariant = "tonalSpot", watchFace = true),
            ca = CustomCaConfig("root.crt", "-----BEGIN CERTIFICATE-----\nABC\n-----END CERTIFICATE-----"),
            clientCert = ClientCertConfig("me.p12", "AQID", ""),
            edge = EdgeAccessConfig.ServiceToken("PB.EXAMPLE.COM", "cid", "csec"),
        )
        val encoded = WatchConfigCodec.encode(config)
        assertEquals(1, encoded["v"])
        assertTrue(encoded.values.none { it == null })
        assertFalse("apiKey" in encoded)
        assertEquals("jwt_secret_tok", encoded["jwt"])
        assertEquals("mike", encoded["username"])
        assertEquals("pw_secret", encoded["password"])
        assertEquals("", encoded["certPassword"])
        assertTrue(encoded["edge"] is String)

        val wireBytes = WatchConfigCodec.encodeBytes(config)
        val decodedMap = WatchWireCodec.decodeMapOrNull(wireBytes)
        assertNotNull(decodedMap)
        val decoded = WatchConfigCodec.decode(decodedMap!!)
        assertNotNull(decoded)
        decoded!!
        assertEquals(profile, decoded.profile)
        assertNull(decoded.apiKey)
        assertEquals("jwt_secret_tok", decoded.jwt)
        assertEquals("mike", decoded.username)
        assertEquals("pw_secret", decoded.password)
        assertEquals(config.theme, decoded.theme)
        assertEquals(config.ca, decoded.ca)
        assertEquals(config.clientCert, decoded.clientCert)
        assertTrue(decoded.edge is EdgeAccessConfig.ServiceToken)

        // API_KEY mode omits jwt/username/password; NONE mode omits all auth secrets.
        val apiKeyMap = WatchConfigCodec.encode(
            config.copy(profile = profile.copy(authMode = AuthMode.API_KEY), apiKey = "bb_key"),
        )
        assertEquals("bb_key", apiKeyMap["apiKey"])
        assertFalse("jwt" in apiKeyMap)
        assertFalse("username" in apiKeyMap)
        assertFalse("password" in apiKeyMap)

        val noneMap = WatchConfigCodec.encode(
            config.copy(profile = profile.copy(authMode = AuthMode.NONE)),
        )
        for (k in listOf("apiKey", "jwt", "username", "password")) {
            assertFalse("$k should be omitted in NONE mode", k in noneMap)
        }

        // Omitting ca/clientCert/edge omits their keys (clears them on the watch).
        val minimal = WatchConfigCodec.encode(WatchConfig(profile = ServerProfile("https://pb.example.com", AuthMode.NONE)))
        for (k in listOf("caName", "caPem", "certName", "certData", "certPassword", "edge", "accentSeed", "accentVariant", "watchFace")) {
            assertFalse("$k should be omitted when absent", k in minimal)
        }

        // Host-mismatch and HTTP edge credentials are dropped.
        val wrongHost = WatchConfigCodec.encode(
            WatchConfig(
                profile = ServerProfile("https://pb.example.com", AuthMode.NONE),
                edge = EdgeAccessConfig.ServiceToken("other.example.com", "cid", "csec"),
            ),
        )
        assertFalse("edge" in wrongHost)

        val plainHttp = WatchConfigCodec.encode(
            WatchConfig(
                profile = ServerProfile("http://pb.example.com", AuthMode.NONE),
                edge = EdgeAccessConfig.ServiceToken("pb.example.com", "cid", "csec"),
            ),
        )
        assertFalse("edge" in plainHttp)

        val dumped = config.toString()
        for (secret in listOf("jwt_secret_tok", "pw_secret", "should_be_omitted_in_jwt_mode")) {
            assertFalse("WatchConfig.toString leaked $secret", secret in dumped)
        }
    }

    // --- EdgeAccessConfig & secret redaction ---

    @Test
    fun edgeAccessConfig_appliesToAndRedactsSecrets() {
        val token = EdgeAccessConfig.ServiceToken("PB.Example.COM", "id-1", "sec-xyz")
        assertTrue(token.appliesTo("https://pb.example.com/api/v1/printers/"))
        assertTrue(token.appliesTo("HTTPS://PB.EXAMPLE.COM:8443/x"))
        assertFalse(token.appliesTo("http://pb.example.com"))
        assertFalse(token.appliesTo("https://sub.pb.example.com"))
        assertFalse(token.appliesTo("https://pb.example.com.evil.test"))
        assertFalse(token.appliesTo("not a url"))
        assertFalse(EdgeAccessConfig.ServiceToken("   ", "id", "sec").appliesTo("https://pb.example.com"))
        assertFalse("sec-xyz" in token.toString())

        val header = """{"alg":"RS256"}""".encodeUtf8().base64Url().trimEnd('=')
        val payload = """{"exp":1900000000}""".encodeUtf8().base64Url().trimEnd('=')
        val fakeJwt = "$header.$payload.sig_secret"
        val session = EdgeAccessConfig.BrowserSession.fromCookie("PB.Example.COM", fakeJwt)
        assertNotNull(session)
        session!!
        assertEquals(1_900_000_000_000L, session.expiresAtMs)
        assertTrue(session.appliesTo("https://pb.example.com"))
        assertFalse(session.appliesTo("http://pb.example.com"))
        assertFalse("sig_secret" in session.toString())

        assertFalse("PEM_SECRET" in CustomCaConfig("root", "PEM_SECRET").toString())
        val certStr = ClientCertConfig("me.p12", "BASE64_SECRET", "P12_PASS").toString()
        assertFalse("BASE64_SECRET" in certStr)
        assertFalse("P12_PASS" in certStr)
        val credsStr = StoredCredentials(apiKey = "k1", jwt = "j1", username = "u1", password = "p1").toString()
        for (secret in listOf("k1", "j1", "p1")) {
            assertFalse("StoredCredentials.toString leaked $secret", secret in credsStr)
        }
    }

    // --- CurrentUser.can ---

    @Test
    fun currentUser_canFailsClosedOnMissingPermissionsAndApiKeyDenylist() {
        val adminWithoutPerms = CurrentUser(
            id = 1,
            username = "admin",
            role = "admin",
            isAdmin = true,
            permissions = emptySet(),
            permissionsKnown = true,
        )
        assertFalse(adminWithoutPerms.can("printers:read"))

        val unknownPerms = CurrentUser.fromJson(
            JSONObject("""{"id":2,"username":"alice","is_admin":true,"role":"admin"}"""),
        )!!
        assertFalse(unknownPerms.permissionsKnown)
        assertFalse(unknownPerms.can("printers:read", AuthMode.JWT))
        assertFalse(unknownPerms.can("printers:read", AuthMode.API_KEY))

        val emptyPerms = CurrentUser.fromJson(
            JSONObject("""{"id":3,"username":"bob","permissions":[]}"""),
        )!!
        assertTrue(emptyPerms.permissionsKnown)
        assertFalse(emptyPerms.can("printers:read"))

        val user = CurrentUser(
            id = 4,
            username = "mike",
            permissions = setOf(
                "printers:read",
                "printers:update",
                "settings:update",
                "filaments:update",
                "smart_plugs:delete",
                "groups:read",
                "users:read",
                "users:read_slim",
            ),
            permissionsKnown = true,
        )
        assertTrue(user.can("settings:update", AuthMode.JWT))
        assertTrue(user.can("printers:update", AuthMode.JWT))

        assertFalse(user.can("settings:update", AuthMode.API_KEY))
        assertFalse(user.can("printers:update", AuthMode.API_KEY))
        assertFalse(user.can("filaments:update", AuthMode.API_KEY))
        assertFalse(user.can("smart_plugs:delete", AuthMode.API_KEY))
        assertFalse(user.can("groups:read", AuthMode.API_KEY))
        assertFalse(user.can("users:read", AuthMode.API_KEY))
        assertTrue(user.can("users:read_slim", AuthMode.API_KEY))
        assertTrue(user.can("printers:read", AuthMode.API_KEY))
    }

    // --- QueueItem trimming & queueRemovalFor ---

    @Test
    fun queueItem_trimmingRespectsWearKeyCapsAndQueueRemoval() {
        val fullMap = linkedMapOf<String, Any?>(
            "id" to 10,
            "position" to 1,
            "status" to "pending",
            "printer_id" to 2,
            "printer_name" to "X1C",
            "archive_id" to 3,
            "library_file_id" to 4,
            "archive_name" to "Benchy",
            "library_file_name" to "benchy.3mf",
            "archive_deleted" to false,
            "cleanup_library_after_dispatch" to false,
            "print_time_seconds" to 1800,
            "manual_start" to true,
            "created_by_id" to 5,
            "plate_id" to 1,
            "target_model" to "X1C",
            "sliced_for_model" to "X1C",
            "variants" to listOf(mapOf("library_file_id" to 4)),
            "ams_mapping" to listOf(0, -1),
            "nozzle_rack_choice" to mapOf("1" to 2),
            "completed_at" to null,
            "created_at" to "2026-12-01T00:00:00Z",
            "error_message" to "should be dropped",
            "waiting_reason" to "should be dropped",
            "extra_blob" to "should be dropped",
        )
        val item = QueueItem.fromMap(fullMap)!!
        val listTrimmed = item.trimForWatchList()
        assertTrue(listTrimmed.size <= 22)
        assertTrue(listTrimmed.keys.all { it in QueueItem.WATCH_LIST_KEYS })
        assertTrue(listTrimmed.values.none { it == null })
        assertFalse("error_message" in listTrimmed)
        assertFalse("extra_blob" in listTrimmed)

        val histTrimmed = item.trimForWatchHistory()
        assertTrue(histTrimmed.size <= 6)
        assertTrue(histTrimmed.keys.all { it in QueueItem.WATCH_HISTORY_KEYS })
        assertTrue(histTrimmed.values.none { it == null })
        assertEquals(6, histTrimmed.size)

        val directTrimmed = item.copy(rawMap = null).trimForWatchList()
        assertTrue(directTrimmed.size <= 22)
        assertTrue(directTrimmed.keys.all { it in QueueItem.WATCH_LIST_KEYS })

        assertEquals(QueueRemoval.CANCEL, queueRemovalFor(QueueItemStatusKind.PENDING, printerBusy = true))
        assertEquals(QueueRemoval.CANCEL, queueRemovalFor(QueueItemStatusKind.SCHEDULED, printerBusy = false))
        assertEquals(QueueRemoval.STOP_PRINT, queueRemovalFor(QueueItemStatusKind.PRINTING, printerBusy = true))
        assertEquals(QueueRemoval.STOP_ABANDONED, queueRemovalFor(QueueItemStatusKind.PRINTING, printerBusy = false))
        assertEquals(QueueRemoval.STOP_PRINT, queueRemovalFor(QueueItemStatusKind.PAUSED, printerBusy = true))
        assertEquals(QueueRemoval.STOP_ABANDONED, queueRemovalFor(QueueItemStatusKind.PAUSED, printerBusy = false))
        assertEquals(QueueRemoval.DELETE, queueRemovalFor(QueueItemStatusKind.COMPLETED, printerBusy = false))
        assertEquals(QueueRemoval.DELETE, queueRemovalFor(QueueItemStatusKind.FAILED, printerBusy = true))
        assertEquals(QueueRemoval.DELETE, queueRemovalFor(QueueItemStatusKind.SKIPPED, printerBusy = false))
    }

    // --- BedJogSupport ---

    @Test
    fun bedJogSupport_fromOpenApiFailsClosedAndComputesDistance() {
        fun doc(desc: String) = JSONObject(
            """{"paths":{"/api/v1/printers/{printer_id}/bed-jog":{"post":{"description":"$desc"}}}}""",
        )

        assertEquals(BedJogSupport.UNKNOWN, BedJogSupport.fromOpenApi(null, ServerFlavor.PRINTBUDDY))
        assertEquals(BedJogSupport.UNKNOWN, BedJogSupport.fromOpenApi(JSONObject("""{"paths":{}}"""), ServerFlavor.PRINTBUDDY))
        assertEquals(
            BedJogSupport.DIRECT,
            BedJogSupport.fromOpenApi(doc("Note: ${BedJogSupport.DIRECT_SENTENCE}."), ServerFlavor.PRINTBUDDY),
        )
        assertEquals(
            BedJogSupport.FLIPPED_ON_A1,
            BedJogSupport.fromOpenApi(doc("Note: ${BedJogSupport.FLIP_SENTENCE}."), ServerFlavor.PRINTBUDDY),
        )
        // Neither or both sentences must fail closed on Printbuddy / unknown flavor.
        assertEquals(
            BedJogSupport.UNKNOWN,
            BedJogSupport.fromOpenApi(doc("Moves the bed."), ServerFlavor.PRINTBUDDY),
        )
        assertEquals(
            BedJogSupport.UNKNOWN,
            BedJogSupport.fromOpenApi(
                doc("${BedJogSupport.DIRECT_SENTENCE} ${BedJogSupport.FLIP_SENTENCE}"),
                ServerFlavor.PRINTBUDDY,
            ),
        )
        assertEquals(
            BedJogSupport.DIRECT,
            BedJogSupport.fromOpenApi(doc("Moves the bed."), ServerFlavor.BAMBUDDY),
        )

        // Non-Bambu ignores model & OpenAPI check.
        assertEquals(10.0, BedJogSupport.distance(true, 10.0, null, BedJogSupport.UNKNOWN, isBambu = false)!!, 0.001)
        assertEquals(-10.0, BedJogSupport.distance(false, 10.0, null, BedJogSupport.UNKNOWN, isBambu = false)!!, 0.001)

        // Bambu without model is disabled.
        assertNull(BedJogSupport.distance(true, 10.0, null, BedJogSupport.DIRECT, isBambu = true))
        assertNull(BedJogSupport.distance(true, 10.0, " ", BedJogSupport.DIRECT, isBambu = true))

        // CoreXY (X1C): up raises plate -> closes gap (-step).
        assertEquals(-10.0, BedJogSupport.distance(true, 10.0, "X1C", BedJogSupport.UNKNOWN)!!, 0.001)
        assertEquals(10.0, BedJogSupport.distance(false, 10.0, "X1C", BedJogSupport.UNKNOWN)!!, 0.001)

        // A1 family (bed slinger): depends on server, fails closed on UNKNOWN.
        for (model in listOf("A1", "A1 Mini", "a1-mini", "N1", "N2S")) {
            assertNull(BedJogSupport.distance(true, 10.0, model, BedJogSupport.UNKNOWN))
            assertEquals(10.0, BedJogSupport.distance(true, 10.0, model, BedJogSupport.DIRECT)!!, 0.001)
            assertEquals(-10.0, BedJogSupport.distance(true, 10.0, model, BedJogSupport.FLIPPED_ON_A1)!!, 0.001)
        }
    }

    // --- Additional contract-trap checks ---

    @Test
    fun contractTraps_folderZeroClearSpoolClearColorPipeAndLogin2faOrder() {
        val folderUpdate = FolderCreateUpdate(moveToRoot = true, unlinkProject = true).toUpdateJson()
        assertEquals(0, folderUpdate.getInt("parent_id"))
        assertEquals(0, folderUpdate.getInt("project_id"))

        val nativeSpool = SpoolCreateUpdate(
            material = "PLA",
            rgba = "#112233",
            clears = setOf("subtype", "brand"),
        ).toNativeJson()
        assertEquals("112233FF", nativeSpool.getString("rgba"))
        assertTrue(nativeSpool.isNull("subtype"))
        assertTrue(nativeSpool.isNull("brand"))

        val spoolmanSpool = SpoolCreateUpdate(
            material = "PLA",
            clears = setOf("subtype", "storage_location", "brand"),
        ).toSpoolmanJson()
        assertEquals("", spoolmanSpool.getString("subtype"))
        assertTrue(spoolmanSpool.isNull("storage_location"))
        assertFalse(spoolmanSpool.has("brand"))

        val colors = ColorNameCatalog.fromMap(
            mapOf(
                "colors" to mapOf("ffffff" to "White"),
                "by_material" to mapOf("PLA|Basic|#FFFFFF" to "Jade White"),
            ),
        )
        assertEquals("Jade White", colors.nameOf("#FFFFFF", material = "PLA|Basic"))
        assertEquals("White", colors.nameOf("FFFFFFFF"))
        assertNull(colors.nameOf("00000000"))

        val login = LoginResult.fromResponse(
            map = mapOf(
                "requires_2fa" to true,
                "pre_auth_token" to "pre_tok",
                "access_token" to "should_not_win",
            ),
            setCookieHeaders = listOf("2fa_challenge=ch_val; HttpOnly; Path=/"),
        )
        assertTrue(login is LoginResult.Requires2fa)
        val req2fa = login as LoginResult.Requires2fa
        assertEquals(listOf(TwoFactorMethod.TOTP), req2fa.methods)
        assertEquals("ch_val", req2fa.challengeCookie)
        assertFalse("pre_tok" in req2fa.toString())
        assertFalse("ch_val" in req2fa.toString())
        assertFalse(
            "secret_jwt" in LoginResult.Success("secret_jwt").toString(),
        )
        assertNotNull(ServerProfile.fromJsonString("""{"baseUrl":"https://pb.example.com","authMode":"jwt","label":null}"""))
    }

    @Test
    fun printerHaSelectState_preservesExactOrderAndCasingAndFailsClosed() {
        val parsed = PrinterHaSelectState.fromJson(
            JSONObject(
                """
                {
                  "id": 7,
                  "name": "Live View Camera",
                  "entity_id": "select.h3c_live_view_camera",
                  "state": "BirdsEye",
                  "options": ["main", "BirdsEye", "Nozzle Cam", 42, null],
                  "reachable": true,
                  "show_on_printer_card": true,
                  "show_in_camera_view": true
                }
                """.trimIndent(),
            ),
        )
        assertNotNull(parsed)
        parsed!!
        assertEquals(listOf("main", "BirdsEye", "Nozzle Cam"), parsed.options)
        assertEquals("BirdsEye", parsed.activeOption)
        assertTrue(parsed.showInCameraView)

        // Case mismatch or unreachable yields null activeOption (HA select_option is case-sensitive).
        assertNull(parsed.copy(state = "birdseye").activeOption)
        assertNull(parsed.copy(reachable = false).activeOption)
        assertNull(parsed.copy(state = "unknown").activeOption)

        // Omitted reachable fails closed; missing entity_id returns null.
        val omitted = PrinterHaSelectState.fromMap(
            mapOf("id" to 8, "entity_id" to "input_select.light", "options" to listOf("Off", "Bright")),
        )!!
        assertEquals("input_select.light", omitted.name)
        assertFalse(omitted.reachable)
        assertNull(PrinterHaSelectState.fromMap(mapOf("id" to 9, "name" to "NoEntity")))

        // Pending mutation rows are kept when merging a slower poll result.
        val local = listOf(parsed.copy(state = "main"))
        val fetched = listOf(parsed.copy(state = "BirdsEye"), omitted)
        val merged = tech.printbuddy.mobile.phone.ui.printers.mergeHaSelectStates(local, fetched, setOf(7))
        assertEquals("main", merged[0].state)
        assertEquals(8, merged[1].id)

        // Read/control smart-plug permissions stay permitted for API keys (matching PR #107).
        assertFalse(Permissions.isDeniedForApiKey(Permissions.SMART_PLUGS_READ))
        assertFalse(Permissions.isDeniedForApiKey(Permissions.SMART_PLUGS_CONTROL))
        assertTrue(Permissions.isDeniedForApiKey(Permissions.SMART_PLUGS_CREATE))
    }
}
