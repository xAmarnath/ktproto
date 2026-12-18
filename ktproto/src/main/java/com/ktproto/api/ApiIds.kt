package com.ktproto.api

object ApiIds {
    const val LAYER = 228

    const val INVOKE_WITH_LAYER = 0xda9b0d0d.toInt()
    const val INIT_CONNECTION = 0xc1cd5ea9.toInt()

    const val HELP_GET_CONFIG = 0xc4f9186b.toInt()
    const val CONFIG = 0xcc1a241e.toInt()
    const val DC_OPTION = 0x18b7a10d
    const val NEAREST_DC = 0x8e1a1775.toInt()

    const val USERS_GET_USERS = 0x0d91a548
    const val USERS_GET_FULL_USER = 0xb60f5918.toInt()
    const val USER_FULL = 0x06cbe645

    const val INPUT_USER_SELF = 0xf7c1b13f.toInt()
    const val INPUT_USER = 0xf21158c6.toInt()
    const val INPUT_USER_EMPTY = 0xb98886cf.toInt()

    const val USER = 0xb1b8cc83.toInt()
    const val USER_EMPTY = 0xd3bc4b7a.toInt()

    const val AUTH_IMPORT_BOT_AUTHORIZATION = 0x67a3ff2c
    const val AUTH_EXPORT_AUTHORIZATION = 0xe5bfffcd.toInt()
    const val AUTH_IMPORT_AUTHORIZATION = 0xa57a7dad.toInt()
    const val AUTH_AUTHORIZATION = 0x2ea2c0d4
    const val AUTH_EXPORTED_AUTHORIZATION = 0xb434e2b8.toInt()

    const val UPLOAD_GET_FILE = 0xbe5335be.toInt()
    const val UPLOAD_FILE = 0x096a18d5
    const val UPLOAD_FILE_CDN_REDIRECT = 0xf18cda44.toInt()

    const val INPUT_DOCUMENT_FILE_LOCATION = 0xbad07584.toInt()
    const val INPUT_PHOTO_FILE_LOCATION = 0x40181ffe
    const val INPUT_PEER_PHOTO_FILE_LOCATION = 0x37257e99
    const val INPUT_ENCRYPTED_FILE_LOCATION = 0xf5235d55.toInt()
    const val INPUT_SECURE_FILE_LOCATION = 0xcbc7ee28.toInt()

    const val UPDATES = 0x74ae4240
    const val UPDATES_COMBINED = 0x725b04c3
    const val UPDATE_SHORT = 0x78d4dec1
    const val UPDATE_SHORT_MESSAGE = 0x313bc7f8
    const val UPDATE_SHORT_CHAT_MESSAGE = 0x4d6deea5
    const val UPDATE_SHORT_SENT_MESSAGE = 0x9015e101.toInt()
    const val UPDATES_TOO_LONG = 0xe317af7e.toInt()

    const val UPDATE_NEW_MESSAGE = 0x1f2b0afd
    const val UPDATE_NEW_CHANNEL_MESSAGE = 0x62ba04d9
    const val UPDATE_NEW_SCHEDULED_MESSAGE = 0x39a51dfb
    const val UPDATE_EDIT_MESSAGE = 0xe40370a3.toInt()
    const val UPDATE_EDIT_CHANNEL_MESSAGE = 0x1b3f4df7
    const val UPDATE_DELETE_MESSAGES = 0xa20db0e5.toInt()
    const val UPDATE_DELETE_CHANNEL_MESSAGES = 0xc32d5b12.toInt()
    const val UPDATE_BOT_INLINE_QUERY = 0x496f379c
    const val UPDATE_BOT_INLINE_SEND = 0x12f12a07
    const val UPDATE_BOT_CALLBACK_QUERY = 0xb9cfc48d.toInt()
    const val UPDATE_INLINE_BOT_CALLBACK_QUERY = 0x691e9052
    const val UPDATE_CHANNEL_PARTICIPANT = 0x985d3abb.toInt()
    const val UPDATE_PENDING_JOIN_REQUESTS = 0x7063c3db
    const val UPDATE_BOT_CHAT_INVITE_REQUESTER = 0x7cb34d79

    const val MESSAGES_GET_MESSAGES = 0x63c66506
    const val CHANNELS_GET_MESSAGES = 0xad8c9a23.toInt()
    const val INPUT_MESSAGE_ID = 0xa676a322.toInt()
    const val INPUT_CHANNEL = 0xf35aec28.toInt()
    const val INPUT_CHANNEL_EMPTY = 0xee8c1e86.toInt()
    const val INPUT_CHANNEL_FROM_MESSAGE = 0x5b934f9d
    const val MESSAGES_MESSAGES = 0x1d73e7ea
    const val MESSAGES_MESSAGES_SLICE = 0x5f206716
    const val MESSAGES_CHANNEL_MESSAGES = 0xc776ba4e.toInt()
    const val MESSAGES_MESSAGES_NOT_MODIFIED = 0x74535f21
    const val MESSAGE = 0x7600b9d3
    const val MESSAGE_EMPTY = 0x90a6ca84.toInt()
    const val MESSAGE_SERVICE = 0x7a800e0a
    const val MESSAGE_MEDIA_DOCUMENT = 0x52d8ccd9
    const val MESSAGE_MEDIA_PHOTO = 0xe216eb63.toInt()
    const val MESSAGE_MEDIA_EMPTY = 0x3ded6320
    const val DOCUMENT = 0x8fd4c4d8.toInt()
    const val DOCUMENT_EMPTY = 0x36f8c871
    const val PHOTO = 0xfb197a65.toInt()
    const val PHOTO_EMPTY = 0x2331b22d
    const val PEER_USER = 0x59511722
    const val PEER_CHAT = 0x36c6019a
    const val PEER_CHANNEL = 0xa2a5371e.toInt()

    const val CONTACTS_RESOLVE_USERNAME = 0x725afbbc
    const val CONTACTS_RESOLVED_PEER = 0x7f077ad9
    const val CHANNEL = 0xd49f34c6.toInt()
    const val CHANNEL_FORBIDDEN = 0x17d493d5
    const val CHAT = 0x41cbf256
    const val CHAT_EMPTY = 0x29562865
    const val CHAT_FORBIDDEN = 0x6592a1a7

    const val MESSAGES_GET_HISTORY = 0x4423e6c5
    const val INPUT_PEER_CHANNEL = 0x27bcbbfc
    const val INPUT_PEER_EMPTY = 0x7f3b18ea

    const val MESSAGES_GET_STICKER_SET = 0xc8a0ec74.toInt()
    const val INPUT_STICKER_SET_SHORT_NAME = 0x861cc8a0.toInt()
    const val MESSAGES_STICKER_SET = 0x6e153f16
    const val MESSAGES_STICKER_SET_NOT_MODIFIED = 0xd3f924eb.toInt()
}
