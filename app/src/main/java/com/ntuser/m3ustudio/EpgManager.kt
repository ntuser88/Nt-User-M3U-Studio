
package com.ntuser.m3ustudio

import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.StringReader

data class EpgProgram(
    val channelId: String,
    val title: String,
    val start: String,
    val stop: String,
    val description: String = ""
)

object EpgManager {

    fun parse(xml: String): List<EpgProgram> {
        val programs = mutableListOf<EpgProgram>()

        try {
            val factory = XmlPullParserFactory.newInstance()
            val parser = factory.newPullParser()

            parser.setInput(StringReader(xml))

            var event = parser.eventType
            var channel = ""
            var title = ""
            var start = ""
            var stop = ""
            var description = ""

            while (event != XmlPullParser.END_DOCUMENT) {

                when (event) {

                    XmlPullParser.START_TAG -> {
                        when (parser.name) {
                            "programme" -> {
                                channel = parser.getAttributeValue(
                                    null, "channel"
                                ) ?: ""

                                start = parser.getAttributeValue(
                                    null, "start"
                                ) ?: ""

                                stop = parser.getAttributeValue(
                                    null, "stop"
                                ) ?: ""
                            }

                            "title" -> {
                                title = parser.nextText()
                            }

                            "desc" -> {
                                description = parser.nextText()
                            }
                        }
                    }

                    XmlPullParser.END_TAG -> {
                        if (parser.name == "programme") {
                            programs.add(
                                EpgProgram(
                                    channelId = channel,
                                    title = title,
                                    start = start,
                                    stop = stop,
                                    description = description
                                )
                            )

                            channel = ""
                            title = ""
                            start = ""
                            stop = ""
                            description = ""
                        }
                    }
                }

                event = parser.next()
            }

        } catch (e: Exception) {
            return emptyList()
        }

        return programs
    }
}
