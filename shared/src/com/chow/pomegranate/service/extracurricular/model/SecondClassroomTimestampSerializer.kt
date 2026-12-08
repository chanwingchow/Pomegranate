package com.chow.pomegranate.service.extracurricular.model

import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.parseOrNull
import kotlinx.datetime.toInstant
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonPrimitive
import kotlin.time.Instant

internal val secondClassroomTimeZone = TimeZone.of("Asia/Shanghai")

/** 优先解析接口的日期时间字符串，兼容旧版毫秒时间戳。 */
internal object SecondClassroomTimestampSerializer : KSerializer<Long> {
    override val descriptor = PrimitiveSerialDescriptor("SecondClassroomTimestamp", PrimitiveKind.LONG)

    override fun deserialize(decoder: Decoder): Long {
        if (decoder !is JsonDecoder) return decoder.decodeLong()

        val value = (decoder.decodeJsonElement() as? JsonPrimitive)?.content
            ?: throw SerializationException("Expected a Second Classroom timestamp")

        val dateTime = value.trim().replace(' ', 'T')
        val instant = Instant.parseOrNull(dateTime)
            ?: LocalDateTime.parseOrNull(dateTime)?.toInstant(secondClassroomTimeZone)
        return instant?.toEpochMilliseconds()
            ?: value.toLongOrNull()
            ?: throw SerializationException("Invalid Second Classroom timestamp: $value")
    }

    override fun serialize(encoder: Encoder, value: Long) = encoder.encodeLong(value)
}
