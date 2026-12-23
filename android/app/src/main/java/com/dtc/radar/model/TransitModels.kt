package com.dtc.radar.model

data class BusStop(
    val id: String,
    val name: String,
    val lat: Double,
    val lng: Double,
    val distanceMeters: Int = 0
)

data class NextStopEta(
    val name: String,
    val distanceMeters: Int,
    val etaMinutes: Int,
    val etaTime: String
)

data class BusInfo(
    val id: String,
    val route: String,
    val lat: Double,
    val lng: Double,
    val speedKmh: Int,
    val nextStop: String,
    val distanceToNextMeters: Int,
    val etaMins: Int,
    val etaTime: String,
    val ageSeconds: Long
)

object DelhiMasterStops {
    val stops: List<BusStop> = listOf(
        BusStop("DS1", "Kashmere Gate ISBT", 28.6665, 77.2285),
        BusStop("DS2", "Anand Vihar ISBT", 28.6469, 77.3160),
        BusStop("DS3", "Sarai Kale Khan ISBT", 28.5912, 77.2588),
        BusStop("DS4", "Shivaji Stadium Terminal", 28.6297, 77.2140),
        BusStop("DS5", "AIIMS Ring Road", 28.5672, 77.2100),
        BusStop("DS6", "Dhaula Kuan Flyover", 28.5921, 77.1616),
        BusStop("DS7", "Uttam Nagar Terminal", 28.6219, 77.0543),
        BusStop("DS8", "Nehru Place Bus Terminal", 28.5492, 77.2533),
        BusStop("DS9", "Azadpur Terminal", 28.7076, 77.1755),
        BusStop("DS10", "Badarpur Border Terminal", 28.4988, 77.3015),
        BusStop("DS11", "Saket Metro / Press Enclave", 28.5204, 77.2131),
        BusStop("DS12", "Lajpat Nagar Ring Road", 28.5700, 77.2374),
        BusStop("DS13", "Karol Bagh Metro", 28.6445, 77.1888),
        BusStop("DS14", "Janakpuri District Centre", 28.6294, 77.0778),
        BusStop("DS15", "Rohini Sector 22 Terminal", 28.7231, 77.0682),
        BusStop("DS16", "Mehrauli Terminal", 28.5175, 77.1856),
        BusStop("DS17", "Dwarka Sector 10 Metro", 28.5813, 77.0583),
        BusStop("DS18", "ITO Ring Road Bus Stand", 28.6289, 77.2415),
        BusStop("DS19", "Shadipur Depot", 28.6517, 77.1581),
        BusStop("DS20", "Mayur Vihar Phase 1 Pocket 1", 28.6045, 77.2946),
        BusStop("DS21", "Moti Nagar Metro Stand", 28.6578, 77.1425),
        BusStop("DS22", "Rajouri Garden Terminal", 28.6489, 77.1215),
        BusStop("DS23", "Punjabi Bagh Club", 28.6685, 77.1322),
        BusStop("DS24", "Tilak Nagar Terminal", 28.6366, 77.0964),
        BusStop("DS25", "Hauz Khas Metro Stop", 28.5431, 77.2065),
        BusStop("DS26", "Munirka Bus Stand", 28.5576, 77.1742),
        BusStop("DS27", "INA Colony / Dilli Haat", 28.5744, 77.2091),
        BusStop("DS28", "South Extension Ring Road", 28.5714, 77.2225),
        BusStop("DS29", "Moolchand Hospital Stand", 28.5670, 77.2340),
        BusStop("DS30", "Ashram Chowk Bus Stand", 28.5711, 77.2599)
    )
}
