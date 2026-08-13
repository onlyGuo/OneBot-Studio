import { firstOf, messageText } from './api'

export function normalizeBot(bot = {}) {
  const onlineRaw = firstOf(bot, ['online', 'connected', 'isOnline', 'status'], false)
  const online = onlineRaw === true || ['online', 'connected', 'ready', 'OPEN'].includes(String(onlineRaw))
  return {
    ...bot,
    id: firstOf(bot, ['id', 'botId', 'bot_id', 'selfId', 'self_id']),
    name: firstOf(bot, ['name', 'displayName', 'nickname', 'botName'], '未命名 Bot'),
    accountId: firstOf(bot, ['selfId', 'self_id', 'qq', 'accountId'], ''),
    wsUrl: firstOf(bot, ['wsUrl', 'ws_url', 'url', 'endpoint'], ''),
    token: firstOf(bot, ['token', 'accessToken', 'access_token'], ''),
    online,
    status: online ? 'online' : firstOf(bot, ['status'], 'offline'),
    lastMessageAt: firstOf(bot, ['lastMessageAt', 'last_message_at', 'lastMessageTime']),
    avatar: firstOf(bot, ['avatar', 'avatarUrl', 'avatar_url'], ''),
    llm: {
      type: firstOf(bot.llm || {}, ['type'], ''),
      baseUrl: firstOf(bot.llm || {}, ['baseUrl', 'base_url'], ''),
      model: firstOf(bot.llm || {}, ['model'], ''),
      apiKey: firstOf(bot.llm || {}, ['apiKey', 'api_key'], ''),
      thinkingEnabled: firstOf(bot.llm || {}, ['thinkingEnabled', 'thinking_enabled'], null),
      configured: Boolean(firstOf(bot.llm || {}, ['configured'], false)),
    },
  }
}

export function normalizeConversation(item = {}) {
  const typeRaw = String(firstOf(item, ['type', 'detailType', 'detail_type', 'conversationType'], 'private')).toLowerCase()
  const type = ['group', 'group_chat', 'groupchat'].includes(typeRaw) ? 'group' : 'private'
  const nested = item.friend || item.group || item.target || {}
  return {
    ...item,
    id: firstOf(item, ['targetId', 'target_id', 'peerId', 'peer_id', 'conversationId', 'id'], firstOf(nested, ['id', 'userId', 'groupId'])),
    conversationId: firstOf(item, ['conversationId', 'conversation_id', 'id']),
    type,
    name: firstOf(item, ['name', 'title', 'displayName', 'remark', 'nickname'], firstOf(nested, ['name', 'remark', 'nickname'], type === 'group' ? '未命名群聊' : '未命名联系人')),
    avatar: firstOf(item, ['avatar', 'avatarUrl'], firstOf(nested, ['avatar', 'avatarUrl'], '')),
    summary: messageText(item.lastMessage || item),
    lastMessageAt: firstOf(item, ['lastMessageAt', 'last_message_at', 'lastMessage.time', 'time', 'updatedAt']),
    unread: Number(firstOf(item, ['unread', 'unreadCount', 'unread_count'], 0)) || 0,
  }
}

export function normalizeFriend(item = {}) {
  return {
    ...item,
    id: firstOf(item, ['userId', 'user_id', 'qq', 'id']),
    type: 'private',
    name: firstOf(item, ['remark', 'displayName', 'nickname', 'name'], '未命名联系人'),
    nickname: firstOf(item, ['nickname', 'name'], ''),
    groupName: firstOf(item, ['groupName', 'group_name', 'category', 'group'], '我的好友'),
    avatar: firstOf(item, ['avatar', 'avatarUrl', 'avatar_url'], ''),
    summary: messageText(item.lastMessage || item),
    lastMessageAt: firstOf(item, ['lastMessageAt', 'last_message_at', 'lastMessage.time']),
    unread: Number(firstOf(item, ['unread', 'unreadCount', 'unread_count'], 0)) || 0,
  }
}

export function normalizeGroup(item = {}) {
  return {
    ...item,
    id: firstOf(item, ['groupId', 'group_id', 'id']),
    type: 'group',
    name: firstOf(item, ['groupName', 'group_name', 'displayName', 'name'], '未命名群聊'),
    avatar: firstOf(item, ['avatar', 'avatarUrl', 'avatar_url'], ''),
    summary: messageText(item.lastMessage || item),
    lastMessageAt: firstOf(item, ['lastMessageAt', 'last_message_at', 'lastMessage.time']),
    unread: Number(firstOf(item, ['unread', 'unreadCount', 'unread_count'], 0)) || 0,
    memberCount: Number(firstOf(item, ['memberCount', 'member_count'], 0)) || 0,
  }
}

export function normalizeMessage(item = {}, bot = {}) {
  const sender = item.sender || {}
  const senderId = firstOf(item, ['senderId', 'sender_id', 'userId', 'user_id'], firstOf(sender, ['userId', 'user_id', 'id']))
  const selfId = String(firstOf(bot, ['accountId', 'selfId', 'self_id', 'id'], ''))
  return {
    ...item,
    id: firstOf(item, ['id', 'messageId', 'message_id'], `${firstOf(item, ['time'], Date.now())}-${Math.random()}`),
    // The persistence id and OneBot's message_id are different identities. Keep
    // them separate so a persisted `message.sent` event can be de-duplicated
    // against the implementation's later `message_sent` echo without breaking
    // database-id based history pagination.
    protocolMessageId: firstOf(item, ['protocolMessageId', 'protocol_message_id', 'messageId', 'message_id']),
    conversationId: firstOf(item, ['conversationId', 'conversation_id']),
    text: messageText(item),
    segments: Array.isArray(item.segments) ? item.segments : Array.isArray(item.message) ? item.message : Array.isArray(item.content) ? item.content : null,
    time: firstOf(item, ['sentAt', 'sent_at', 'time', 'timestamp', 'createdAt', 'created_at']),
    senderId,
    senderName: firstOf(item, ['senderName', 'sender_name'], firstOf(sender, ['card', 'nickname', 'name'], String(senderId || '未知'))),
    avatar: firstOf(item, ['avatar'], firstOf(sender, ['avatar', 'avatarUrl'], senderId ? `https://q1.qlogo.cn/g?b=qq&nk=${senderId}&s=100` : '')),
    own: String(item.direction).toLowerCase() === 'out' || Boolean(firstOf(item, ['own', 'self', 'isSelf'], false)) || (selfId && String(senderId) === selfId),
    replyTo: firstOf(item, ['replyTo', 'reply_to']),
  }
}
