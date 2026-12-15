package com.deanxworld.domain.catalog

import com.deanxworld.domain.model.FrontierDiscipline
import com.deanxworld.domain.model.FrontierDiscipline.AEROSPACE
import com.deanxworld.domain.model.FrontierDiscipline.AI
import com.deanxworld.domain.model.FrontierDiscipline.BIOLOGY
import com.deanxworld.domain.model.FrontierDiscipline.CIVIL
import com.deanxworld.domain.model.FrontierDiscipline.COMPUTING
import com.deanxworld.domain.model.FrontierDiscipline.ENERGY
import com.deanxworld.domain.model.FrontierDiscipline.MANUFACTURING
import com.deanxworld.domain.model.FrontierDiscipline.MATERIALS
import com.deanxworld.domain.model.FrontierDiscipline.MEDICINE
import com.deanxworld.domain.model.FrontierDiscipline.NUCLEAR
import com.deanxworld.domain.model.FrontierDiscipline.ROBOTICS
import com.deanxworld.domain.model.FrontierDiscipline.THERMODYNAMICS
import com.deanxworld.domain.model.FrontierDiscipline.WATER
import com.deanxworld.domain.model.FrontierEffect
import com.deanxworld.domain.model.FrontierEffect.DEMAND
import com.deanxworld.domain.model.FrontierEffect.GENERATION
import com.deanxworld.domain.model.FrontierEffect.MEDICAL
import com.deanxworld.domain.model.FrontierEffect.RESEARCH
import com.deanxworld.domain.model.TechNode

/**
 * Phase 6B: the Limitless Combinatorial Frontier (DESIGN.md §11.D).
 *
 * New nodes come only from a curated matrix of real discipline pairs, each with a handful of real
 * engineering mechanisms. A line deepens step by step (lab demonstration, field pilot, full-scale
 * deployment, standardization, then numbered generations), so the tree never ends but never turns
 * into word salad or science fiction. A node is fully described by its id,
 * `F:<pairId>:<mechanismKey>:<depth>`, which is also the de-duplication key.
 */
object FrontierCatalog {

    class Mechanism(val key: String, val name: String, val effect: FrontierEffect, val handsOn: Boolean, val finding: String)

    class Pair(val id: String, val a: FrontierDiscipline, val b: FrontierDiscipline, val mechanisms: List<Mechanism>) {
        val label: String get() = "${a.label} × ${b.label}"
    }

    private fun m(key: String, name: String, effect: FrontierEffect, handsOn: Boolean, finding: String) = Mechanism(key, name, effect, handsOn, finding)

    val pairs: List<Pair> = listOf(
        Pair(
            "MAT_CIV", MATERIALS, CIVIL,
            listOf(
                m("SELF_HEALING_CONCRETE", "Self-Healing Concrete", DEMAND, true, "bacteria-seeded concrete seals hairline cracks before water reaches the rebar"),
                m("FRP_BRIDGES", "Fiber-Reinforced Polymer Bridge Decks", RESEARCH, true, "polymer decks carry the same load at a fraction of the weight and do not corrode"),
                m("CLT_TOWERS", "Cross-Laminated Timber Towers", DEMAND, true, "engineered timber panels store carbon and cut embodied energy in mid-rise buildings"),
                m("BASE_ISOLATION", "Seismic Base Isolation", RESEARCH, true, "laminated rubber bearings decouple a building from ground shaking"),
            ),
        ),
        Pair(
            "AI_MED", AI, MEDICINE,
            listOf(
                m("DIAGNOSTIC_IMAGING", "Diagnostic Imaging Models", MEDICAL, false, "trained models flag fractures and tumours on scans for a physician's review"),
                m("CLINICAL_DECISION", "Clinical Decision Support", MEDICAL, false, "drug-interaction and dosage checks catch errors before medicine is given"),
                m("PROTEIN_FOLDING", "Protein Structure Prediction", RESEARCH, false, "predicted protein shapes shorten the search for new drug targets"),
                m("TRIAGE_OPTIMIZATION", "Hospital Triage Optimization", MEDICAL, false, "queue models shorten waits for the most urgent patients"),
            ),
        ),
        Pair(
            "THERMO_COMP", THERMODYNAMICS, COMPUTING,
            listOf(
                m("IMMERSION_COOLING", "Liquid Immersion Cooling", DEMAND, true, "servers bathed in dielectric fluid shed heat without chillers"),
                m("WASTE_HEAT_REUSE", "Data Center Waste-Heat District Heating", DEMAND, true, "server exhaust heat warms homes and greenhouses through a hot-water loop"),
                m("VOLTAGE_SCALING", "Dynamic Voltage and Frequency Scaling", DEMAND, false, "processors slow down and drop voltage when the load is light"),
            ),
        ),
        Pair(
            "NUC_MAT", NUCLEAR, MATERIALS,
            listOf(
                m("ATF_CLADDING", "Accident-Tolerant Fuel Cladding", GENERATION, true, "coated cladding resists oxidation at temperatures that would fail zirconium"),
                m("RAD_HARD_ALLOYS", "Radiation-Resistant Reactor Alloys", GENERATION, true, "oxide-dispersion steels swell less under neutron bombardment"),
                m("SMR_VESSELS", "Small Modular Reactor Pressure Vessels", GENERATION, true, "factory-built vessels shorten construction and simplify inspection"),
                m("FUEL_RECYCLING", "Spent Fuel Reprocessing", GENERATION, true, "recovered uranium and plutonium return to the fuel cycle and shrink the waste"),
            ),
        ),
        Pair(
            "BIO_WATER", BIOLOGY, WATER,
            listOf(
                m("MEMBRANE_BIOREACTORS", "Membrane Bioreactors", FrontierEffect.WATER, true, "microbes digest wastewater while membranes hold back solids and pathogens"),
                m("CONSTRUCTED_WETLANDS", "Constructed Wetlands", FrontierEffect.WATER, true, "reed beds polish treated water with almost no energy"),
                m("NUTRIENT_RECOVERY", "Algal Nutrient Recovery", FrontierEffect.WATER, true, "algae strip nitrogen and phosphorus and become fertilizer"),
                m("BIOFILM_MONITORING", "Pipe Biofilm Monitoring", MEDICAL, false, "sensors catch bacterial growth in mains before it reaches a tap"),
            ),
        ),
        Pair(
            "ROB_MFG", ROBOTICS, MANUFACTURING,
            listOf(
                m("COBOT_ASSEMBLY", "Collaborative Assembly Robots", RESEARCH, true, "force-limited arms work safely beside people on the line"),
                m("VISION_INSPECTION", "Machine-Vision Quality Inspection", RESEARCH, false, "cameras find defects too small or too fast for the eye"),
                m("ADDITIVE_CELLS", "Additive Manufacturing Cells", RESEARCH, true, "printed parts replace tooling for short runs and spares"),
                m("PREDICTIVE_MAINTENANCE", "Predictive Maintenance", DEMAND, false, "vibration analysis schedules repairs before a machine fails"),
            ),
        ),
        Pair(
            "AI_GRID", AI, ENERGY,
            listOf(
                m("LOAD_FORECASTING", "Grid Load Forecasting", DEMAND, false, "hour-ahead forecasts let plants ramp before demand arrives"),
                m("DEMAND_RESPONSE", "Demand Response Scheduling", DEMAND, false, "flexible loads shift to off-peak hours and flatten the peak"),
                m("FAULT_ISOLATION", "Automated Fault Location and Isolation", GENERATION, false, "smart switches isolate a fault and reroute power in seconds"),
            ),
        ),
        Pair(
            "MAT_ENERGY", MATERIALS, ENERGY,
            listOf(
                m("PEROVSKITE_SOLAR", "Perovskite-Silicon Tandem Solar Cells", GENERATION, true, "a perovskite layer over silicon captures more of the spectrum"),
                m("SOLID_STATE_BATTERIES", "Solid-State Grid Batteries", GENERATION, true, "ceramic electrolytes store more energy without flammable liquid"),
                m("HTS_CABLES", "High-Temperature Superconducting Cables", DEMAND, true, "cooled ceramic conductors carry power with almost no resistive loss"),
            ),
        ),
        Pair(
            "BIO_MED", BIOLOGY, MEDICINE,
            listOf(
                m("MRNA_PLATFORMS", "mRNA Vaccine Platforms", MEDICAL, true, "a new antigen can be encoded and tested in weeks instead of years"),
                m("GENE_THERAPY", "CRISPR Gene Therapy", MEDICAL, true, "targeted edits correct single-gene disorders in a patient's own cells"),
                m("ORGANOID_SCREENING", "Organoid Drug Screening", RESEARCH, true, "lab-grown mini-organs predict a drug's effect before human trials"),
                m("SENOLYTICS", "Senolytic Therapies", MEDICAL, true, "clearing senescent cells eases age-related inflammation"),
            ),
        ),
        Pair(
            "AERO_COMP", AEROSPACE, COMPUTING,
            listOf(
                m("EARTH_OBSERVATION", "Satellite Earth Observation", RESEARCH, false, "orbital imagery tracks crops, coastlines and storms across the island"),
                m("AUTONOMOUS_FLIGHT", "Autonomous Flight Control", RESEARCH, true, "fly-by-wire computers hold an aircraft steady through gusts"),
                m("BOOSTER_RECOVERY", "Reusable Booster Recovery", GENERATION, true, "guided boosters land for reuse and cut the cost of each launch"),
            ),
        ),
        Pair(
            "CIV_WATER", CIVIL, WATER,
            listOf(
                m("REVERSE_OSMOSIS", "Reverse Osmosis Desalination", FrontierEffect.WATER, true, "high-pressure membranes turn seawater into drinking water"),
                m("SMART_METERING", "Smart Water Metering", FrontierEffect.WATER, false, "meters find leaks by comparing what enters and leaves each district"),
                m("STORMWATER_RETENTION", "Stormwater Retention Systems", FrontierEffect.WATER, true, "underground tanks and permeable streets keep floods out of the river"),
            ),
        ),
        Pair(
            "THERMO_NUC", THERMODYNAMICS, NUCLEAR,
            listOf(
                m("PASSIVE_COOLING", "Passive Reactor Cooling", GENERATION, true, "natural circulation cools a shut-down reactor with no pumps"),
                m("SUPERCRITICAL_CO2", "Supercritical CO2 Turbines", GENERATION, true, "compact CO2 turbines convert reactor heat at higher efficiency than steam"),
            ),
        ),
    )

    val pairById: Map<String, Pair> = pairs.associateBy { it.id }

    /** Lab demonstration, field pilot, full-scale deployment, standardization, then generations. */
    fun stage(depth: Int): String = when (depth) {
        1 -> "Lab Demonstration"
        2 -> "Field Pilot"
        3 -> "Full-Scale Deployment"
        4 -> "Standardization"
        else -> "Generation ${depth - 3}"
    }

    fun id(pairId: String, mechanismKey: String, depth: Int) = "F:$pairId:$mechanismKey:$depth"

    fun isFrontier(id: String) = id.startsWith("F:")

    /** Base cost ramps gently with depth; the planner adds a ramp for how much is already known. */
    fun cost(depth: Int): Long = TechCatalog.FRONTIER_BASE_COST * (100 + 25L * (depth - 1)) / 100

    private val cache = java.util.concurrent.ConcurrentHashMap<String, TechNode.Frontier>()

    /** The node an id describes, or null if it isn't a well-formed curated frontier id. */
    fun node(id: String): TechNode.Frontier? {
        if (!isFrontier(id)) return null
        cache[id]?.let { return it }
        val parts = id.split(':')
        if (parts.size != 4) return null
        val pair = pairById[parts[1]] ?: return null
        val mech = pair.mechanisms.firstOrNull { it.key == parts[2] } ?: return null
        val depth = parts[3].toIntOrNull()?.takeIf { it >= 1 } ?: return null
        return TechNode.Frontier(
            id = id, name = "${mech.name}: ${stage(depth)}", cost = cost(depth),
            disciplineRoleId = pair.a.seedRoleId, specialistRoleId = pair.a.specialistRoleId,
            retrySpecialistRoleId = pair.b.specialistRoleId, isPrototype = mech.handsOn,
            pairId = pair.id, disciplineA = pair.a, disciplineB = pair.b, mechanismKey = mech.key,
            mechanism = mech.name, depth = depth, effect = mech.effect,
        ).also { cache[id] = it }
    }

    fun mechanism(node: TechNode.Frontier): Mechanism = pairById.getValue(node.pairId).mechanisms.first { it.key == node.mechanismKey }

    /** Words no frontier node may ever contain: the matrix is grounded engineering, not fiction. */
    val forbidden = listOf("warp", "teleport", "antigravity", "anti-gravity", "psionic", "magic", "time travel", "perpetual motion", "faster-than-light", "nanite")
}

/** Phase 6B: one lookup for every research node, core or frontier. */
object Techs {
    fun node(id: String?): TechNode? = id?.let { TechCatalog.byId[it] ?: FrontierCatalog.node(it) }
    fun name(id: String?): String? = node(id)?.name
}
