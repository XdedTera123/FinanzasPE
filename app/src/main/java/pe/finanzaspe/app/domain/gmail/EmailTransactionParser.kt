package pe.finanzaspe.app.domain.gmail

interface EmailTransactionParser {
    val id: String
    fun canParse(message: NormalizedEmailMessage): Boolean
    fun parse(message: NormalizedEmailMessage): EmailParseResult?
    fun decision(message: NormalizedEmailMessage): ParserDecision = ParserDecision(
        source = null,
        matchedTemplate = null,
        classification = "UNKNOWN",
        evidenceCount = 0,
        rejectionReasons = listOf("NO_DIAGNOSTIC"),
        selectedAmountContext = null,
        selectedMerchantSource = null
    )
}

class EmailParserEngine(
    private val parsers: List<EmailTransactionParser> = defaultParsers()
) {
    fun parse(message: NormalizedEmailMessage): Pair<String, EmailParseResult>? {
        for (parser in parsers) {
            if (parser.canParse(message)) {
                val result = parser.parse(message)
                if (result != null) return parser.id to result
                return null
            }
        }
        return null
    }

    fun decision(message: NormalizedEmailMessage): ParserDecision {
        for (parser in parsers) {
            if (parser.canParse(message)) return parser.decision(message)
        }
        return ParserDecision(
            source = null,
            matchedTemplate = null,
            classification = "NOT_RECOGNIZED",
            evidenceCount = 0,
            rejectionReasons = listOf("UNSUPPORTED_SOURCE"),
            selectedAmountContext = null,
            selectedMerchantSource = null
        )
    }

    fun bcpDiagnostics(message: NormalizedEmailMessage): BcpTemplateDiagnostics? {
        return parsers.filterIsInstance<BcpEmailParser>().firstOrNull()?.diagnostics(message)
    }

    companion object {
        val SUPPORTED_FINANCIAL_SOURCES = setOf("BCP", "YAPE")

        fun defaultParsers(): List<EmailTransactionParser> = listOf(
            BcpEmailParser(),
            YapeEmailParser()
        )
    }
}
