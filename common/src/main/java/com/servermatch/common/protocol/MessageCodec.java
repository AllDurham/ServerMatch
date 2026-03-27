package com.servermatch.common.protocol;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;

/**
 * Plugin Messaging 消息编解码工具。
 * <p>
 * 消息二进制格式：
 * <pre>
 * [Modified UTF-8] Subchannel 枚举的 name()
 * [Modified UTF-8] JSON payload 字符串
 * </pre>
 * <p>
 * 所有消息类型通过 {@link Subchannel} 枚举标识，不使用魔法字符串。
 */
public final class MessageCodec {

    private static final Gson GSON = new GsonBuilder()
            .disableHtmlEscaping()
            .create();

    private MessageCodec() {
    }

    /**
     * 将消息编码为字节数组。
     *
     * @param subchannel 消息类型
     * @param payload    数据对象，将被 Gson 序列化为 JSON
     * @return 编码后的字节数组
     */
    public static byte[] encode(Subchannel subchannel, Object payload) {
        try {
            var bytes = new ByteArrayOutputStream(256);
            var out = new DataOutputStream(bytes);
            out.writeUTF(subchannel.name());
            out.writeUTF(GSON.toJson(payload));
            return bytes.toByteArray();
        } catch (IOException e) {
            throw new RuntimeException("Failed to encode plugin message", e);
        }
    }

    /**
     * 从字节数组解码消息。
     *
     * @param data 原始字节数组
     * @return 解码结果，包含 {@link Subchannel} 和 JSON 字符串
     * @throws IOException 数据格式错误或未知 subchannel 时抛出
     */
    public static DecodedMessage decode(byte[] data) throws IOException {
        var in = new DataInputStream(new ByteArrayInputStream(data));
        String subchannelName = in.readUTF();
        String json = in.readUTF();

        Subchannel subchannel;
        try {
            subchannel = Subchannel.valueOf(subchannelName);
        } catch (IllegalArgumentException e) {
            throw new IOException("Unknown subchannel: " + subchannelName, e);
        }

        return new DecodedMessage(subchannel, json);
    }

    /**
     * 将 JSON 字符串反序列化为指定类型。
     */
    public static <T> T fromJson(String json, Class<T> clazz) {
        return GSON.fromJson(json, clazz);
    }

    /**
     * 将对象序列化为 JSON 字符串。
     */
    public static String toJson(Object obj) {
        return GSON.toJson(obj);
    }

    /**
     * 解码后的消息容器。
     *
     * @param subchannel 消息类型枚举
     * @param json       JSON 格式的 payload 字符串
     */
    public record DecodedMessage(
            Subchannel subchannel,
            String json
    ) {
        /**
         * 将 JSON payload 反序列化为指定类型。
         */
        public <T> T parsePayload(Class<T> clazz) {
            return MessageCodec.fromJson(json, clazz);
        }
    }
}