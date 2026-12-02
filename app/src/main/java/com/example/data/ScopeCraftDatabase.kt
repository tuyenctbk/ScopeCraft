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
                supplierReference = ""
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
                supplierReference = ""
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
                supplierReference = ""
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
                supplierReference = ""
            ),
            PriceBookItemEntity(
                skuCode = "PRP-MASK-KIT",
                name = "Painter's Tape, Plastic & Rosin Masking Pack",
                tradeCategory = TradeTemplateType.INTERIOR_PAINT.name,
                unit = "kit",
                budgetPrice = 18.00,
                standardPrice = 26.00,
                proPrice = 35.00,
                coverageInfo = "1 standard room floor & fixture protection",
                supplierReference = ""
            ),
            PriceBookItemEntity(
                skuCode = "PRP-ROLLER-SET",
                name = "Microfiber 9\" Roller Covers, Tray Liners & Brushes",
                tradeCategory = TradeTemplateType.INTERIOR_PAINT.name,
                unit = "set",
                budgetPrice = 16.00,
                standardPrice = 22.00,
                proPrice = 30.00,
                coverageInfo = "Per room job consumables",
                supplierReference = ""
            ),

            // Drywall Repair & Skim Coat SKUs
            PriceBookItemEntity(
                skuCode = "DRY-SHT-12",
                name = "1/2\" × 4' × 8' Lightweight Drywall Gypsum Board",
                tradeCategory = TradeTemplateType.DRYWALL_REPAIR.name,
                unit = "sheet",
                budgetPrice = 14.50,
                standardPrice = 17.80,
                proPrice = 22.50,
                coverageInfo = "32 sq ft per 4×8 sheet",
                supplierReference = ""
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
                supplierReference = ""
            ),
            PriceBookItemEntity(
                skuCode = "DRY-HOTMUD-45",
                name = "45-Minute Setting Joint Compound (18 lb Bag)",
                tradeCategory = TradeTemplateType.DRYWALL_REPAIR.name,
                unit = "bag",
                budgetPrice = 13.00,
                standardPrice = 16.50,
                proPrice = 21.00,
                coverageInfo = "Same-day crack & deep patch fill",
                supplierReference = ""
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
                supplierReference = ""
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
                supplierReference = ""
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
                supplierReference = ""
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
                supplierReference = ""
            ),
            PriceBookItemEntity(
                skuCode = "TRM-CAULK-FAST",
                name = "Elastomeric Trim Caulk, Wood Filler & 18ga Brads",
                tradeCategory = TradeTemplateType.TRIM_BASEBOARD.name,
                unit = "kit",
                budgetPrice = 16.00,
                standardPrice = 22.50,
                proPrice = 31.00,
                coverageInfo = "Up to 80 linear ft of baseboard seams",
                supplierReference = ""
            ),

            // LVP Flooring SKUs
            PriceBookItemEntity(
                skuCode = "FLR-LVP-20MIL",
                name = "Waterproof Click-Lock Luxury Vinyl Plank Flooring (20 mil)",
                tradeCategory = TradeTemplateType.FLOORING_LVP.name,
                unit = "sqft",
                budgetPrice = 2.49,
                standardPrice = 3.39,
                proPrice = 4.59,
                coverageInfo = "Includes attached pad (+10% cut waste)",
                supplierReference = ""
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
                supplierReference = ""
            ),

            // General Handyman & Site Fees
            PriceBookItemEntity(
                skuCode = "HND-DISPOSAL",
                name = "Jobsite Debris Bagging, Vacuuming & Haul-Away",
                tradeCategory = TradeTemplateType.HANDYMAN_TM.name,
                unit = "ea",
                budgetPrice = 35.00,
                standardPrice = 50.00,
                proPrice = 75.00,
                coverageInfo = "Contractor bags & disposal fee",
                supplierReference = ""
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
                supplierReference = ""
            )
        )
    }
}
