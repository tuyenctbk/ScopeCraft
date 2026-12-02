package com.example.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        QuoteEntity::class,
        PriceBookItemEntity::class,
        ContractorProfileEntity::class,
        JobWalkthrough::class
    ],
    version = 4,
    exportSchema = false
)
@TypeConverters(JobWalkthroughConverters::class)
abstract class ScopeCraftDatabase : RoomDatabase() {
    abstract fun scopeCraftDao(): ScopeCraftDao
    abstract fun jobWalkthroughDao(): JobWalkthroughDao

    companion object {
        @Volatile
        private var INSTANCE: ScopeCraftDatabase? = null

        private const val CREATE_JOB_WALKTHROUGHS_SQL = """
            CREATE TABLE IF NOT EXISTS `job_walkthroughs` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `timestamp` INTEGER NOT NULL,
                `status` TEXT NOT NULL,
                `file_paths` TEXT NOT NULL,
                `transcript` TEXT NOT NULL,
                `length` REAL NOT NULL,
                `width` REAL NOT NULL,
                `height` REAL NOT NULL,
                `title` TEXT NOT NULL,
                `client_name` TEXT NOT NULL,
                `job_address` TEXT NOT NULL,
                `trade_type` TEXT NOT NULL,
                `capture_tier` TEXT NOT NULL,
                `measurement_source` TEXT NOT NULL,
                `scope_chips` TEXT NOT NULL,
                `linked_quote_id` INTEGER
            )
        """

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(CREATE_JOB_WALKTHROUGHS_SQL.trimIndent())
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("DROP TABLE IF EXISTS `job_walkthroughs`")
                db.execSQL(CREATE_JOB_WALKTHROUGHS_SQL.trimIndent())
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("DROP TABLE IF EXISTS `job_walkthroughs`")
                db.execSQL(CREATE_JOB_WALKTHROUGHS_SQL.trimIndent())
            }
        }

        fun getInstance(context: Context): ScopeCraftDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    ScopeCraftDatabase::class.java,
                    "scopecraft_field.db"
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
                    .fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                INSTANCE = instance
                instance
            }
        }

        fun defaultPriceBookCatalog(): List<PriceBookItemEntity> = listOf(
            // Interior Painting SKUs
            PriceBookItemEntity(
                skuCode = "PNT-WALL-EGG",
                name = "Interior Acrylic Latex Wall Paint (Eggshell, 1 Gal)",
                tradeCategory = TradeTemplateType.INTERIOR_PAINT.name,
                unit = "gal",
                budgetPrice = 34.00,
                standardPrice = 48.00,
                proPrice = 68.00,
                coverageInfo = "350–400 sq ft / gal per coat",
                supplierReference = "Sherwin-Williams ProMar 200 / Behr Pro"
            ),
            PriceBookItemEntity(
                skuCode = "PNT-CEIL-FLT",
                name = "Ultra-Flat Ceiling White Paint (1 Gal)",
                tradeCategory = TradeTemplateType.INTERIOR_PAINT.name,
                unit = "gal",
                budgetPrice = 28.00,
                standardPrice = 38.00,
                proPrice = 52.00,
                coverageInfo = "350 sq ft / gal",
                supplierReference = "SW Eminence / Benjamin Moore Ceiling"
            ),
            PriceBookItemEntity(
                skuCode = "PNT-TRIM-SGL",
                name = "Urethane Alkyd Enamel Trim & Door Paint (Semi-Gloss, 1 Gal)",
                tradeCategory = TradeTemplateType.INTERIOR_PAINT.name,
                unit = "gal",
                budgetPrice = 44.00,
                standardPrice = 62.00,
                proPrice = 84.00,
                coverageInfo = "400 linear ft of trim / gal",
                supplierReference = "SW Emerald Urethane / BM Advance"
            ),
            PriceBookItemEntity(
                skuCode = "PRM-STAIN-GAL",
                name = "High-Hide Stain-Blocking Primer & Sealer (1 Gal)",
                tradeCategory = TradeTemplateType.INTERIOR_PAINT.name,
                unit = "gal",
                budgetPrice = 26.00,
                standardPrice = 34.50,
                proPrice = 46.00,
                coverageInfo = "300–350 sq ft / gal",
                supplierReference = "KILZ 2 / Zinsser Bulls Eye 1-2-3"
            ),
            PriceBookItemEntity(
                skuCode = "PRP-MASK-KIT",
                name = "Pro Painter's Tape, Plastic & Rosin Masking Pack",
                tradeCategory = TradeTemplateType.INTERIOR_PAINT.name,
                unit = "kit",
                budgetPrice = 18.00,
                standardPrice = 26.00,
                proPrice = 35.00,
                coverageInfo = "1 standard room floor & fixture protection",
                supplierReference = "3M ScotchBlue + Hand-Masker Film"
            ),
            PriceBookItemEntity(
                skuCode = "PRP-ROLLER-SET",
                name = "Microfiber 9\" Roller Covers, Tray Liners & Brush Consumables",
                tradeCategory = TradeTemplateType.INTERIOR_PAINT.name,
                unit = "set",
                budgetPrice = 16.00,
                standardPrice = 22.00,
                proPrice = 30.00,
                coverageInfo = "Per room job consumables",
                supplierReference = "Wooster Pro / Purdy 3/8\" Nap"
            ),

            // Drywall Repair & Skim Coat SKUs
            PriceBookItemEntity(
                skuCode = "DRY-SHT-12",
                name = "1/2\" × 4' × 8' UltraLight Drywall Gypsum Board",
                tradeCategory = TradeTemplateType.DRYWALL_REPAIR.name,
                unit = "sheet",
                budgetPrice = 14.50,
                standardPrice = 17.80,
                proPrice = 22.50,
                coverageInfo = "32 sq ft per 4×8 sheet",
                supplierReference = "USG Sheetrock UltraLight"
            ),
            PriceBookItemEntity(
                skuCode = "DRY-MUD-45G",
                name = "All-Purpose Ready-Mixed Joint Compound (4.5 Gal Pail)",
                tradeCategory = TradeTemplateType.DRYWALL_REPAIR.name,
                unit = "bucket",
                budgetPrice = 19.50,
                standardPrice = 24.00,
                proPrice = 29.50,
                coverageInfo = "Covers ~120 sq ft Level 4 skim coat",
                supplierReference = "USG Plus 3 / Green Lid Pail"
            ),
            PriceBookItemEntity(
                skuCode = "DRY-HOTMUD-45",
                name = "Easy Sand 45-Minute Setting Joint Compound (18 lb Bag)",
                tradeCategory = TradeTemplateType.DRYWALL_REPAIR.name,
                unit = "bag",
                budgetPrice = 13.00,
                standardPrice = 16.50,
                proPrice = 21.00,
                coverageInfo = "Same-day crack & deep patch fill",
                supplierReference = "USG Sheetrock Easy Sand 45"
            ),
            PriceBookItemEntity(
                skuCode = "DRY-TAPE-MESH",
                name = "Fiberglass Mesh & Paper Drywall Joint Tape + Screws",
                tradeCategory = TradeTemplateType.DRYWALL_REPAIR.name,
                unit = "roll",
                budgetPrice = 9.50,
                standardPrice = 13.50,
                proPrice = 18.00,
                coverageInfo = "150 linear ft joint reinforcement",
                supplierReference = "FibaTape + 1-1/4\" Coarse Drywall Screws"
            ),
            PriceBookItemEntity(
                skuCode = "DRY-SAND-PVA",
                name = "PVA Drywall Sealer Primer & Fine Sanding Sponges",
                tradeCategory = TradeTemplateType.DRYWALL_REPAIR.name,
                unit = "kit",
                budgetPrice = 22.00,
                standardPrice = 29.00,
                proPrice = 38.00,
                coverageInfo = "Seals raw skim coat before topcoat",
                supplierReference = "KILZ PVA Drywall Primer + 180/220 Grit"
            ),

            // Trim & Baseboard Carpentry SKUs
            PriceBookItemEntity(
                skuCode = "TRM-BASE-MDF4",
                name = "Primed Colonial / Craftsman Baseboard (9/16\" × 4-1/4\")",
                tradeCategory = TradeTemplateType.TRIM_BASEBOARD.name,
                unit = "lf",
                budgetPrice = 1.65,
                standardPrice = 2.35,
                proPrice = 3.60,
                coverageInfo = "Per linear foot (+10% miters/waste)",
                supplierReference = "MDF Standard / Finger-Jointed Pine Pro"
            ),
            PriceBookItemEntity(
                skuCode = "TRM-SHOE-QR",
                name = "Primed Quarter-Round Shoe Molding (1/2\" × 3/4\")",
                tradeCategory = TradeTemplateType.TRIM_BASEBOARD.name,
                unit = "lf",
                budgetPrice = 0.85,
                standardPrice = 1.15,
                proPrice = 1.65,
                coverageInfo = "Per linear foot floor transition",
                supplierReference = "Primed Pine Shoe Molding"
            ),
            PriceBookItemEntity(
                skuCode = "TRM-CAULK-FAST",
                name = "Alex Flex Elastomeric Trim Caulk, Wood Filler & 18ga Brads",
                tradeCategory = TradeTemplateType.TRIM_BASEBOARD.name,
                unit = "kit",
                budgetPrice = 16.00,
                standardPrice = 22.50,
                proPrice = 31.00,
                coverageInfo = "Up to 80 linear ft of baseboard seams",
                supplierReference = "DAP Alex Flex + 2\" 18ga Brad Nails"
            ),

            // LVP Flooring SKUs
            PriceBookItemEntity(
                skuCode = "FLR-LVP-20MIL",
                name = "Waterproof Click-Lock Luxury Vinyl Plank Flooring (20 mil Wear Layer)",
                tradeCategory = TradeTemplateType.FLOORING_LVP.name,
                unit = "sqft",
                budgetPrice = 2.49,
                standardPrice = 3.39,
                proPrice = 4.59,
                coverageInfo = "Includes attached pad (+10% cut waste)",
                supplierReference = "LifeProof / Shaw Pro Rigid Core"
            ),
            PriceBookItemEntity(
                skuCode = "FLR-UNDER-VPR",
                name = "6-Mil Moisture Vapor Barrier & Transition Strip Kit",
                tradeCategory = TradeTemplateType.FLOORING_LVP.name,
                unit = "kit",
                budgetPrice = 28.00,
                standardPrice = 39.00,
                proPrice = 54.00,
                coverageInfo = "Covers up to 250 sq ft subfloor",
                supplierReference = "Roberts Moisture Barricade + T-Molding"
            ),

            // General Handyman & Site Fees
            PriceBookItemEntity(
                skuCode = "HND-DISPOSAL",
                name = "Jobsite Debris Bagging, Vacuuming & Dump Haul-Away",
                tradeCategory = TradeTemplateType.HANDYMAN_TM.name,
                unit = "ea",
                budgetPrice = 35.00,
                standardPrice = 50.00,
                proPrice = 75.00,
                coverageInfo = "Contractor bags & disposal fee",
                supplierReference = "Heavy-Duty 3-Mil Contractor Bags"
            ),
            PriceBookItemEntity(
                skuCode = "HND-HDWR-MISC",
                name = "Fasteners, Anchors, Cover Plates & Shop Consumables",
                tradeCategory = TradeTemplateType.HANDYMAN_TM.name,
                unit = "kit",
                budgetPrice = 18.00,
                standardPrice = 28.00,
                proPrice = 42.00,
                coverageInfo = "Standard service call hardware allowance",
                supplierReference = "Truck Stock Consumables"
            )
        )

        fun defaultSampleQuotes(): List<QuoteEntity> {
            val sample1Items = listOf(
                QuoteLineItem(
                    name = "All-Purpose Ready-Mixed Joint Compound (4.5 Gal Pail)",
                    category = "MATERIAL",
                    skuCode = "DRY-MUD-45G",
                    quantity = 1.0,
                    unit = "bucket",
                    unitPrice = 24.00,
                    budgetPrice = 19.50,
                    standardPrice = 24.00,
                    proPrice = 29.50,
                    notes = "Skim coat south cracked wall & tape seams"
                ),
                QuoteLineItem(
                    name = "High-Hide Stain-Blocking Primer & Sealer (1 Gal)",
                    category = "MATERIAL",
                    skuCode = "PRM-STAIN-GAL",
                    quantity = 1.0,
                    unit = "gal",
                    unitPrice = 34.50,
                    budgetPrice = 26.00,
                    standardPrice = 34.50,
                    proPrice = 46.00,
                    notes = "Prime skim-coated wall & bare baseboards"
                ),
                QuoteLineItem(
                    name = "Interior Acrylic Latex Wall Paint (Eggshell, 1 Gal)",
                    category = "MATERIAL",
                    skuCode = "PNT-WALL-EGG",
                    quantity = 2.0,
                    unit = "gal",
                    unitPrice = 48.00,
                    budgetPrice = 34.00,
                    standardPrice = 48.00,
                    proPrice = 68.00,
                    notes = "2 finish coats on 381 net sq ft walls"
                ),
                QuoteLineItem(
                    name = "Urethane Alkyd Enamel Trim & Door Paint (Semi-Gloss, 1 Gal)",
                    category = "MATERIAL",
                    skuCode = "PNT-TRIM-SGL",
                    quantity = 1.0,
                    unit = "gal",
                    unitPrice = 62.00,
                    budgetPrice = 44.00,
                    standardPrice = 62.00,
                    proPrice = 84.00,
                    notes = "White semi-gloss for trim, window & baseboards"
                ),
                QuoteLineItem(
                    name = "Primed Colonial / Craftsman Baseboard (9/16\" × 4-1/4\")",
                    category = "MATERIAL",
                    skuCode = "TRM-BASE-MDF4",
                    quantity = 58.0,
                    unit = "lf",
                    unitPrice = 2.35,
                    budgetPrice = 1.65,
                    standardPrice = 2.35,
                    proPrice = 3.60,
                    notes = "52 LF perimeter + 10% miter/cut waste"
                ),
                QuoteLineItem(
                    name = "Pro Painter's Tape, Plastic & Rosin Masking Pack",
                    category = "MATERIAL",
                    skuCode = "PRP-MASK-KIT",
                    quantity = 1.0,
                    unit = "kit",
                    unitPrice = 26.00,
                    budgetPrice = 18.00,
                    standardPrice = 26.00,
                    proPrice = 35.00,
                    notes = "Floor & carpet protection"
                ),
                QuoteLineItem(
                    name = "Drywall Crack Repair & Level 4 Skim Coat Labor",
                    category = "LABOR",
                    skuCode = "LAB-DRY-SKIM",
                    quantity = 3.5,
                    unit = "hrs",
                    unitPrice = 75.00,
                    notes = "Scrape loose plaster, tape, 2 skim passes & wet/fine sand"
                ),
                QuoteLineItem(
                    name = "Baseboard Demo, Miter Cut, Nail, Caulk & Putty Labor",
                    category = "LABOR",
                    skuCode = "LAB-TRIM-INST",
                    quantity = 3.0,
                    unit = "hrs",
                    unitPrice = 75.00,
                    notes = "52 linear ft perimeter baseboard replacement"
                ),
                QuoteLineItem(
                    name = "Prime, Cut-In, Roll 2 Wall Coats & Enamel Trim Labor",
                    category = "LABOR",
                    skuCode = "LAB-PNT-ROOM",
                    quantity = 5.0,
                    unit = "hrs",
                    unitPrice = 75.00,
                    notes = "Full 12×14 bedroom wall + trim finish painting"
                )
            )

            return listOf(
                QuoteEntity(
                    title = "Guest Bedroom Wall Skim, Repaint & Baseboards",
                    clientName = "Sarah & David Jenkins",
                    clientPhone = "(512) 555-0148",
                    jobAddress = "1408 Oakmont Trail, Austin TX",
                    tradeType = TradeTemplateType.INTERIOR_PAINT.name,
                    captureTier = CaptureTier.VIDEO_WALKTHROUGH.name,
                    status = QuoteStatus.AI_GENERATED.name,
                    lengthFt = 14,
                    widthFt = 12,
                    ceilingHeightFt = 8,
                    dimensionSource = DimensionSource.AI_VISUAL_EST.name,
                    materialTier = MaterialQualityTier.STANDARD.name,
                    hourlyLaborRate = 75.0,
                    materialMarkupPercent = 20.0,
                    taxRatePercent = 8.25,
                    voiceTranscript = "We're in the 12 by 14 guest bedroom with 8-foot ceilings. We're skimming this cracked south wall, priming, painting the walls two coats eggshell, painting the trim white, and replacing all 52 feet of baseboards.",
                    aiInspectionSummary = "Detected diagonal settling crack (~6 ft) on south drywall elevation, scuffed colonial baseboards requiring full 52 LF replacement (+10% waste = 58 LF), and 381 net paintable wall sq ft (using 80\" interior door frame as visual scale reference).",
                    fallbackBannerNote = "Analyzed via Gemini 3.8 Flash Multimodal + Matched to Local Pro Price Book",
                    scopeChipsJson = QuoteEntity.encodeStringList(
                        listOf("skim_coat", "spot_prime", "paint_walls_2c", "paint_trim", "replace_baseboards", "caulk_putty")
                    ),
                    lineItemsJson = QuoteEntity.encodeLineItems(sample1Items),
                    exclusionsJson = QuoteEntity.encodeStringList(DEFAULT_SCOPE_EXCLUSIONS.take(4)),
                    capturedFramesJson = QuoteEntity.encodeStringList(
                        listOf("South Wall Diagonal Plaster Crack", "East Window Trim & Baseboard Corner", "80-Inch Door Frame Scale Reference")
                    ),
                    createdAt = System.currentTimeMillis() - 3600_000L,
                    updatedAt = System.currentTimeMillis() - 1800_000L
                )
            )
        }
    }
}
