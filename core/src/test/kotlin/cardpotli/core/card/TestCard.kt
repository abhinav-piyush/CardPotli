package cardpotli.core.card

/**
 * Test numbers published by payment companies. These are the only card numbers allowed in this
 * repository. Sources: docs/research/04-nfc-hardening-ui.md, part D5.
 */
enum class TestCard(val digits: String, val network: CardNetwork) {
    VISA("4242424242424242", CardNetwork.VISA),
    VISA_RAZORPAY("4012888888881881", CardNetwork.VISA),
    MASTERCARD("5555555555554444", CardNetwork.MASTERCARD),
    MASTERCARD_2_SERIES("2223003122003222", CardNetwork.MASTERCARD),
    AMEX("378282246310005", CardNetwork.AMEX),
    AMEX_2("371449635398431", CardNetwork.AMEX),
    RUPAY("6527658900001005", CardNetwork.RUPAY),
    DINERS_14("36227206271667", CardNetwork.DINERS),
    DINERS_16("3056930009020004", CardNetwork.DINERS),
    DISCOVER("6011111111111117", CardNetwork.DISCOVER),
    DISCOVER_ADYEN("6445644564456445", CardNetwork.DISCOVER),
    JCB("3566002020360505", CardNetwork.JCB),
    MAESTRO("6771798021000008", CardNetwork.MAESTRO),
    MAESTRO_2("5000550000000029", CardNetwork.MAESTRO),
    UNIONPAY("6205500000000000004", CardNetwork.UNKNOWN),
}
