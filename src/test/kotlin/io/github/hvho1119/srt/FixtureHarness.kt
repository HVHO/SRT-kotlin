package io.github.hvho1119.srt

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.nio.file.Files
import java.nio.file.Path
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.util.stream.Collectors

internal object FixtureHarness {
    private val json = Json { ignoreUnknownKeys = true }
    private val emailRegex = Regex("[^@]+@[^@]+\\.[^@]+")
    private val phoneNumberRegex = Regex("(\\d{3})-(\\d{3,4})-(\\d{4})")

    fun classifyLoginIdentifier(identifier: String): LoginMode = when {
        emailRegex.matches(identifier) -> LoginMode.EMAIL
        phoneNumberRegex.matches(identifier) -> LoginMode.PHONE_NUMBER
        else -> LoginMode.MEMBERSHIP_ID
    }

    fun loadParityRows(): List<ParityRow> {
        val root = resourceObject("parity/parity-matrix.json")
        return root.array("rows").map { element ->
            val row = element.jsonObject
            ParityRow(
                id = row.string("id"),
                feature = row.string("feature"),
                status = row.string("status"),
                pythonReferences = row.stringArray("pythonReferences"),
                kotlinTests = row.stringArray("kotlinTests"),
                fixtures = row.stringArray("fixtures"),
            )
        }
    }

    fun loadLoginFixture(path: String): LoginFixture {
        val root = resourceObject(path)
        val commandMap = root.objectValue("commandMap")
        val userMap = root.objectValue("userMap")
        return LoginFixture(
            result = root["strResult"]?.jsonPrimitive?.contentOrNull,
            returnCode = root["RTNCD"]?.jsonPrimitive?.contentOrNull,
            message = root["MSG"]?.jsonPrimitive?.contentOrNull ?: userMap["MSG"]?.jsonPrimitive?.contentOrNull,
            loginModeCode = commandMap["srchDvCd"]?.jsonPrimitive?.contentOrNull,
            searchValue = commandMap["srchDvNm"]?.jsonPrimitive?.contentOrNull,
            loginIdIndex = commandMap["login_idIdx"]?.jsonPrimitive?.contentOrNull,
            loginIdValue = commandMap["login_idVal"]?.jsonPrimitive?.contentOrNull,
            membershipNumber = userMap["MB_CRD_NO"]?.jsonPrimitive?.contentOrNull,
            customerNumber = userMap["CUST_MG_NO"]?.jsonPrimitive?.contentOrNull,
            mobilePhone = userMap["MBL_PHONE"]?.jsonPrimitive?.contentOrNull,
        )
    }

    fun loadPaymentResult(path: String): PaymentResult {
        val root = resourceObject(path)
        val resultRow = root.objectValue("outDataSets").array("dsOutput0").first().jsonObject
        val ticketRow = root.objectValue("outDataSets")["dsOutput2"]?.jsonArray?.firstOrNull()?.jsonObject
        return PaymentResult(
            success = resultRow.string("strResult") == "SUCC",
            messageCode = resultRow.string("msgCd"),
            message = resultRow.string("msgTxt"),
            totalPrice = resultRow["totPrc"]?.let { it.jsonPrimitive.content.toLong() },
            ticketSeatNumber = ticketRow?.get("seatNo")?.jsonPrimitive?.contentOrNull,
            seatClassName = ticketRow?.get("psrmClCdNm")?.jsonPrimitive?.contentOrNull,
            passengerTypeName = ticketRow?.get("psgTpCdNm")?.jsonPrimitive?.contentOrNull,
        )
    }

    fun loadSearchFixture(path: String): CanonicalSearchFixture {
        val root = resourceObject(path)
        val request = root.objectValue("request")
        val trainRecords = root.array("trains").map { trainElement ->
            val trainObject = trainElement.jsonObject
            val seatStates = trainObject.objectValue("seatStates")
            CanonicalTrainRecord(
                train = parseTrain(trainObject),
                generalSeatState = seatStates.string("general"),
                specialSeatState = seatStates.string("special"),
                waitlistCode = seatStates.string("waitlistCode"),
            )
        }
        return CanonicalSearchFixture(
            request = SearchRequest(
                departureStation = Station(request.string("departureStation")),
                arrivalStation = Station(request.string("arrivalStation")),
                departureDate = LocalDate.parse(request.string("departureDate")),
                departureTime = LocalTime.parse(request.string("departureTime")),
                timeLimit = request["timeLimit"]?.jsonPrimitive?.contentOrNull?.let(LocalTime::parse),
                availableOnly = request.boolean("availableOnly"),
            ),
            trains = trainRecords,
            selectedTrainNumber = root.string("selectedTrainNumber"),
        )
    }

    fun loadReservationFixture(path: String): CanonicalReservationFixture {
        val root = resourceObject(path)
        val request = root.objectValue("request")
        val searchFixturePath = root.string("searchFixture")
        val searchFixture = loadSearchFixture(searchFixturePath)
        val selectedTrainNumber = root.string("selectedTrainNumber")
        val selectedTrain = searchFixture.trains.first { it.train.trainNumber == selectedTrainNumber }.train
        val reservation = root.objectValue("reservation")
        val linkedFixtures = root.objectValue("linkedFixtures")
        return CanonicalReservationFixture(
            searchFixturePath = searchFixturePath,
            selectedTrainNumber = selectedTrainNumber,
            request = ReservationRequest(
                train = selectedTrain,
                passengers = request.array("passengers").map { passengerElement ->
                    val passenger = passengerElement.jsonObject
                    Passenger(
                        type = PassengerType.valueOf(passenger.string("type")),
                        count = passenger.intValue("count"),
                    )
                },
                seatPreference = SeatPreference.valueOf(request.string("seatPreference")),
            ),
            reservation = Reservation(
                reservationId = reservation.string("reservationId"),
                train = selectedTrain,
                passengerCount = reservation.intValue("passengerCount"),
                totalPrice = reservation.longValue("totalPrice"),
                paymentDeadline = reservation["paymentDeadline"]?.jsonPrimitive?.contentOrNull?.let(LocalDateTime::parse),
                paid = reservation.boolean("paid"),
            ),
            reservationsFixturePath = linkedFixtures.string("reservations"),
            ticketFixturePath = linkedFixtures.string("ticketDetail"),
            cancelFixturePath = linkedFixtures.string("cancel"),
        )
    }

    fun loadReservationsFixture(path: String): CanonicalReservationsFixture {
        val root = resourceObject(path)
        return CanonicalReservationsFixture(
            reservations = root.array("reservations").map { element ->
                val reservation = element.jsonObject
                CanonicalReservationRecord(
                    reservation = Reservation(
                        reservationId = reservation.string("reservationId"),
                        train = parseTrain(reservation.objectValue("train")),
                        passengerCount = reservation.intValue("passengerCount"),
                        totalPrice = reservation.longValue("totalPrice"),
                        paymentDeadline = reservation["paymentDeadline"]?.jsonPrimitive?.contentOrNull?.let(LocalDateTime::parse),
                        paid = reservation.boolean("paid"),
                    ),
                    ticketFixturePath = reservation.string("ticketDetailFixture"),
                )
            },
        )
    }

    fun loadTicketFixture(path: String): CanonicalTicketFixture {
        val root = resourceObject(path)
        return CanonicalTicketFixture(
            reservationId = root.string("reservationId"),
            tickets = root.array("tickets").map { element ->
                val ticket = element.jsonObject
                Ticket(
                    reservationId = root.string("reservationId"),
                    passenger = Passenger(
                        type = PassengerType.valueOf(ticket.string("passengerType")),
                        count = ticket["count"]?.jsonPrimitive?.contentOrNull?.toInt() ?: 1,
                    ),
                    carNumber = ticket["carNumber"]?.jsonPrimitive?.contentOrNull,
                    seatNumber = ticket["seatNumber"]?.jsonPrimitive?.contentOrNull,
                    price = ticket.longValue("price"),
                    discount = ticket.longValue("discount"),
                )
            },
        )
    }

    fun loadCancelFixture(path: String): CanonicalCancelFixture {
        val root = resourceObject(path)
        return CanonicalCancelFixture(
            reservationId = root.string("reservationId"),
            cancelled = root.boolean("cancelled"),
            messageCode = root.string("messageCode"),
            message = root.string("message"),
            sourceReservationFixture = root.string("sourceReservationFixture"),
        )
    }

    fun loadStandbyFixture(path: String): CanonicalStandbyFixture {
        val root = resourceObject(path)
        val request = root.objectValue("request")
        val searchFixturePath = root.string("searchFixture")
        val searchFixture = loadSearchFixture(searchFixturePath)
        val selectedTrainNumber = root.string("selectedTrainNumber")
        val selectedTrain = searchFixture.trains.first { it.train.trainNumber == selectedTrainNumber }.train
        val reservation = root.objectValue("reservation")
        return CanonicalStandbyFixture(
            searchFixturePath = searchFixturePath,
            selectedTrainNumber = selectedTrainNumber,
            jobId = root.string("jobId"),
            request = ReservationRequest(
                train = selectedTrain,
                passengers = request.array("passengers").map { passengerElement ->
                    val passenger = passengerElement.jsonObject
                    Passenger(
                        type = PassengerType.valueOf(passenger.string("type")),
                        count = passenger.intValue("count"),
                    )
                },
                seatPreference = SeatPreference.valueOf(request.string("seatPreference")),
            ),
            mobilePhone = request.string("mobilePhone"),
            reservation = Reservation(
                reservationId = reservation.string("reservationId"),
                train = selectedTrain,
                passengerCount = reservation.intValue("passengerCount"),
                totalPrice = reservation.longValue("totalPrice"),
                paymentDeadline = reservation["paymentDeadline"]?.jsonPrimitive?.contentOrNull?.let(LocalDateTime::parse),
                paid = reservation.boolean("paid"),
            ),
            standbyOptionFixturePath = root.string("standbyOptionFixture"),
        )
    }

    fun loadStandbyOptionFixture(path: String): CanonicalStandbyOptionFixture {
        val root = resourceObject(path)
        return CanonicalStandbyOptionFixture(
            reservationId = root.string("reservationId"),
            agreeSms = root.boolean("agreeSms"),
            agreeClassChange = root.boolean("agreeClassChange"),
            telNo = root.string("telNo"),
            httpStatus = root.intValue("httpStatus"),
        )
    }

    fun loadParityDocumentation(): String = Files.readString(Path.of("docs/parity-matrix.md"))

    fun fixturePathsOnDisk(): Set<String> {
        val root = Path.of("src/test/resources/fixtures")
        Files.newDirectoryStream(root).use {
            // ensure directory exists before walking deeper
        }
        Files.walk(root).use { stream ->
            return stream
                .filter { Files.isRegularFile(it) }
                .map { root.relativize(it).toString().replace('\\', '/') }
                .collect(Collectors.toSet())
        }
    }

    private fun parseTrain(trainObject: JsonObject): Train = Train(
        trainNumber = trainObject.string("trainNumber"),
        departureStation = Station(trainObject.string("departureStation")),
        arrivalStation = Station(trainObject.string("arrivalStation")),
        departureDateTime = LocalDateTime.parse(trainObject.string("departureDateTime")),
        arrivalDateTime = LocalDateTime.parse(trainObject.string("arrivalDateTime")),
        generalSeatsAvailable = trainObject.boolean("generalSeatsAvailable"),
        specialSeatsAvailable = trainObject.boolean("specialSeatsAvailable"),
        waitlistAvailable = trainObject.boolean("waitlistAvailable"),
    )

    private fun resourceObject(path: String): JsonObject = json.parseToJsonElement(resourceText(path)).jsonObject

    private fun resourceText(path: String): String {
        val resource = requireNotNull(javaClass.classLoader.getResource(path)) {
            "Missing fixture resource: $path"
        }
        return resource.openStream().bufferedReader().use { it.readText() }
    }

    private fun JsonObject.objectValue(name: String): JsonObject = getValue(name).jsonObject

    private fun JsonObject.array(name: String): JsonArray = getValue(name).jsonArray

    private fun JsonObject.string(name: String): String = getValue(name).jsonPrimitive.content

    private fun JsonObject.boolean(name: String): Boolean = getValue(name).jsonPrimitive.boolean

    private fun JsonObject.intValue(name: String): Int = getValue(name).jsonPrimitive.content.toInt()

    private fun JsonObject.longValue(name: String): Long = getValue(name).jsonPrimitive.content.toLong()

    private fun JsonObject.stringArray(name: String): List<String> = array(name).map { it.jsonPrimitive.content }
}

internal enum class LoginMode(val pythonCode: String) {
    MEMBERSHIP_ID("1"),
    EMAIL("2"),
    PHONE_NUMBER("3"),
}

internal data class ParityRow(
    val id: String,
    val feature: String,
    val status: String,
    val pythonReferences: List<String>,
    val kotlinTests: List<String>,
    val fixtures: List<String>,
)

internal data class LoginFixture(
    val result: String?,
    val returnCode: String?,
    val message: String?,
    val loginModeCode: String?,
    val searchValue: String?,
    val loginIdIndex: String?,
    val loginIdValue: String?,
    val membershipNumber: String?,
    val customerNumber: String?,
    val mobilePhone: String?,
)

internal data class PaymentResult(
    val success: Boolean,
    val messageCode: String,
    val message: String,
    val totalPrice: Long?,
    val ticketSeatNumber: String?,
    val seatClassName: String?,
    val passengerTypeName: String?,
)

internal data class CanonicalSearchFixture(
    val request: SearchRequest,
    val trains: List<CanonicalTrainRecord>,
    val selectedTrainNumber: String,
)

internal data class CanonicalTrainRecord(
    val train: Train,
    val generalSeatState: String,
    val specialSeatState: String,
    val waitlistCode: String,
)

internal data class CanonicalReservationFixture(
    val searchFixturePath: String,
    val selectedTrainNumber: String,
    val request: ReservationRequest,
    val reservation: Reservation,
    val reservationsFixturePath: String,
    val ticketFixturePath: String,
    val cancelFixturePath: String,
)

internal data class CanonicalReservationsFixture(
    val reservations: List<CanonicalReservationRecord>,
)

internal data class CanonicalReservationRecord(
    val reservation: Reservation,
    val ticketFixturePath: String,
)

internal data class CanonicalTicketFixture(
    val reservationId: String,
    val tickets: List<Ticket>,
)

internal data class CanonicalCancelFixture(
    val reservationId: String,
    val cancelled: Boolean,
    val messageCode: String,
    val message: String,
    val sourceReservationFixture: String,
)

internal data class CanonicalStandbyFixture(
    val searchFixturePath: String,
    val selectedTrainNumber: String,
    val jobId: String,
    val request: ReservationRequest,
    val mobilePhone: String,
    val reservation: Reservation,
    val standbyOptionFixturePath: String,
)

internal data class CanonicalStandbyOptionFixture(
    val reservationId: String,
    val agreeSms: Boolean,
    val agreeClassChange: Boolean,
    val telNo: String,
    val httpStatus: Int,
)
