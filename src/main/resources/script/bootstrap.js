(() => {
  'use strict';

  const hostBot = globalThis.__botBridge;
  const hostConsole = globalThis.__consoleBridge;
  const hostHttp = globalThis.__httpBridge;
  const hostLlm = globalThis.__llmBridge;
  if (!hostBot || !hostConsole || !hostHttp || !hostLlm) {
    throw new Error('OneBot script bridge is unavailable');
  }

  const formatValue = (value) => {
    if (typeof value === 'string') return value;
    if (typeof value === 'bigint') return `${value}n`;
    if (value instanceof Error) return value.stack || `${value.name}: ${value.message}`;
    const seen = new WeakSet();
    try {
      const encoded = JSON.stringify(value, (_key, child) => {
        if (typeof child === 'bigint') return `${child}n`;
        if (child && typeof child === 'object') {
          if (seen.has(child)) return '[Circular]';
          seen.add(child);
        }
        return child;
      });
      return encoded === undefined ? String(value) : encoded;
    } catch (_error) {
      try { return String(value); } catch (_ignored) { return '[Unprintable]'; }
    }
  };

  const writeLog = (level, args) => {
    hostConsole.write(level, Array.from(args, formatValue).join(' '));
  };

  Object.defineProperty(globalThis, 'console', {
    configurable: false,
    enumerable: true,
    writable: false,
    value: Object.freeze({
      debug: (...args) => writeLog('debug', args),
      log: (...args) => writeLog('info', args),
      info: (...args) => writeLog('info', args),
      warn: (...args) => writeLog('warn', args),
      error: (...args) => writeLog('error', args),
    }),
  });

  const call = (action, params = {}) => hostBot.call(String(action), params ?? {});
  const emit = (type, payload = {}) => hostBot.emit(String(type), payload ?? {});

  // Standard OneBot 11 plus widely implemented go-cqhttp/NapCat extensions.
  // Object-style wrappers keep vendor-specific optional parameters available.
  const actionNames = Object.freeze({
    sendPrivateMsg: 'send_private_msg',
    sendGroupMsg: 'send_group_msg',
    sendMsg: 'send_msg',
    deleteMsg: 'delete_msg',
    getMsg: 'get_msg',
    getForwardMsg: 'get_forward_msg',
    sendLike: 'send_like',
    setGroupKick: 'set_group_kick',
    setGroupBan: 'set_group_ban',
    setGroupAnonymousBan: 'set_group_anonymous_ban',
    setGroupWholeBan: 'set_group_whole_ban',
    setGroupAdmin: 'set_group_admin',
    setGroupAnonymous: 'set_group_anonymous',
    setGroupCard: 'set_group_card',
    setGroupName: 'set_group_name',
    setGroupLeave: 'set_group_leave',
    setGroupSpecialTitle: 'set_group_special_title',
    setFriendAddRequest: 'set_friend_add_request',
    setGroupAddRequest: 'set_group_add_request',
    getLoginInfo: 'get_login_info',
    getStrangerInfo: 'get_stranger_info',
    getFriendList: 'get_friend_list',
    getGroupInfo: 'get_group_info',
    getGroupList: 'get_group_list',
    getGroupMemberInfo: 'get_group_member_info',
    getGroupMemberList: 'get_group_member_list',
    getGroupHonorInfo: 'get_group_honor_info',
    getCookies: 'get_cookies',
    getCsrfToken: 'get_csrf_token',
    getCredentials: 'get_credentials',
    getRecord: 'get_record',
    getImage: 'get_image',
    canSendImage: 'can_send_image',
    canSendRecord: 'can_send_record',
    getStatus: 'get_status',
    getVersionInfo: 'get_version_info',
    setRestart: 'set_restart',
    cleanCache: 'clean_cache',
    markMsgAsRead: 'mark_msg_as_read',
    getGroupMsgHistory: 'get_group_msg_history',
    sendPrivateForwardMsg: 'send_private_forward_msg',
    sendGroupForwardMsg: 'send_group_forward_msg',
    getGroupSystemMsg: 'get_group_system_msg',
    getEssenceMsgList: 'get_essence_msg_list',
    setEssenceMsg: 'set_essence_msg',
    deleteEssenceMsg: 'delete_essence_msg',
    getUnidirectionalFriendList: 'get_unidirectional_friend_list',
    deleteFriend: 'delete_friend',
    setFriendRemark: 'set_friend_remark',
    getOnlineClients: 'get_online_clients',
    getGroupAtAllRemain: 'get_group_at_all_remain',
    getGroupFileSystemInfo: 'get_group_file_system_info',
    getGroupRootFiles: 'get_group_root_files',
    getGroupFilesByFolder: 'get_group_files_by_folder',
    getGroupFileUrl: 'get_group_file_url',
    uploadGroupFile: 'upload_group_file',
    deleteGroupFile: 'delete_group_file',
    createGroupFileFolder: 'create_group_file_folder',
    deleteGroupFolder: 'delete_group_folder',
    uploadPrivateFile: 'upload_private_file',
    downloadFile: 'download_file',
    getModelShow: '_get_model_show',
    setModelShow: '_set_model_show',
    setQqProfile: 'set_qq_profile',
    getGuildServiceProfile: 'get_guild_service_profile',
    getGuildList: 'get_guild_list',
    getGuildMetaByGuest: 'get_guild_meta_by_guest',
    getGuildChannelList: 'get_guild_channel_list',
    getGuildMemberList: 'get_guild_member_list',
    getGuildMemberProfile: 'get_guild_member_profile',
    sendGuildChannelMsg: 'send_guild_channel_msg',
    getTopicChannelFeeds: 'get_topic_channel_feeds',
    createGuildRole: 'create_guild_role',
    deleteGuildRole: 'delete_guild_role',
    setGuildMemberRole: 'set_guild_member_role',
    updateGuildRole: 'update_guild_role',
    getGuildRoles: 'get_guild_roles',
    getGroupNotice: '_get_group_notice',
    sendGroupNotice: '_send_group_notice',
    getWordSlices: '.get_word_slices',
    ocrImage: 'ocr_image',
    checkUrlSafely: 'check_url_safely',
    getVipInfo: '_get_vip_info',
  });

  const facade = {
    id: Number(hostBot.botId()),
    call,
    emit,
  };
  for (const [name, action] of Object.entries(actionNames)) {
    facade[name] = (params = {}) => call(action, params);
  }

  // Friendly positional forms used most often in chat automation.
  facade.sendPrivateMessage = (userId, message, autoEscape = false) =>
    call('send_private_msg', { user_id: userId, message, auto_escape: autoEscape });
  facade.sendGroupMessage = (groupId, message, autoEscape = false) =>
    call('send_group_msg', { group_id: groupId, message, auto_escape: autoEscape });
  facade.sendMessage = (messageType, targetId, message, autoEscape = false) => {
    if (messageType === 'private') {
      return facade.sendPrivateMessage(targetId, message, autoEscape);
    }
    if (messageType === 'group') {
      return facade.sendGroupMessage(targetId, message, autoEscape);
    }
    throw new TypeError("messageType must be 'private' or 'group'");
  };
  facade.deleteMessage = (messageId) => call('delete_msg', { message_id: messageId });
  facade.getMessage = (messageId) => call('get_msg', { message_id: messageId });
  facade.sendLikeTo = (userId, times = 1) => call('send_like', { user_id: userId, times });
  facade.kickGroupMember = (groupId, userId, rejectAddRequest = false) =>
    call('set_group_kick', { group_id: groupId, user_id: userId, reject_add_request: rejectAddRequest });
  facade.banGroupMember = (groupId, userId, duration = 1800) =>
    call('set_group_ban', { group_id: groupId, user_id: userId, duration });
  facade.setGroupMuteAll = (groupId, enable = true) =>
    call('set_group_whole_ban', { group_id: groupId, enable });
  facade.setGroupAdministrator = (groupId, userId, enable = true) =>
    call('set_group_admin', { group_id: groupId, user_id: userId, enable });
  facade.setGroupMemberCard = (groupId, userId, card = '') =>
    call('set_group_card', { group_id: groupId, user_id: userId, card });
  facade.approveFriendRequest = (flag, approve = true, remark = '') =>
    call('set_friend_add_request', { flag, approve, remark });
  facade.approveGroupRequest = (flag, subType, approve = true, reason = '') =>
    call('set_group_add_request', { flag, sub_type: subType, approve, reason });

  const bot = Object.freeze(facade);
  Object.defineProperty(globalThis, 'bot', {
    configurable: false,
    enumerable: true,
    writable: false,
    value: bot,
  });

  const http = Object.freeze({
    request: (options) => hostHttp.request(options ?? {}),
    get: (url, options = {}) => hostHttp.request({ ...options, url, method: 'GET' }),
    post: (url, body, options = {}) => hostHttp.request({ ...options, url, body, method: 'POST' }),
    stream: (options, callback) => hostHttp.stream(options ?? {}, callback),
    sse: (url, callback, options = {}) => hostHttp.stream({ ...options, url, mode: 'sse' }, callback),
  });
  Object.defineProperty(globalThis, 'http', {
    configurable: false, enumerable: true, writable: false, value: http,
  });

  const llm = Object.freeze({
    config: () => hostLlm.config(),
    ask: (prompt) => hostLlm.ask(String(prompt)),
    createSession: (options = {}) => hostLlm.createSession(options ?? {}),
    chat: (sessionId, prompt) => hostLlm.chat(String(sessionId), String(prompt)),
    closeSession: (sessionId) => hostLlm.closeSession(String(sessionId)),
  });
  Object.defineProperty(globalThis, 'llm', {
    configurable: false, enumerable: true, writable: false, value: llm,
  });

  const globalAliases = {
    sendMessage: bot.sendMessage,
    sendPrivateMessage: bot.sendPrivateMessage,
    sendGroupMessage: bot.sendGroupMessage,
    deleteMessage: bot.deleteMessage,
    getMessage: bot.getMessage,
    sendLike: bot.sendLikeTo,
    kickGroupMember: bot.kickGroupMember,
    banGroupMember: bot.banGroupMember,
    approveFriendRequest: bot.approveFriendRequest,
    approveGroupRequest: bot.approveGroupRequest,
  };
  for (const [name, fn] of Object.entries(globalAliases)) {
    Object.defineProperty(globalThis, name, {
      configurable: false,
      enumerable: true,
      writable: false,
      value: fn,
    });
  }

  const registry = new Map();
  const registrarFunctions = new Map();
  const addHandler = (type, handler) => {
    if (typeof handler !== 'function') throw new TypeError('event handler must be a function');
    const key = String(type);
    const handlers = registry.get(key) || [];
    handlers.push(handler);
    registry.set(key, handlers);
    return () => {
      const index = handlers.indexOf(handler);
      if (index >= 0) handlers.splice(index, 1);
    };
  };

  Object.defineProperty(globalThis, 'on', {
    configurable: false,
    enumerable: true,
    writable: false,
    value: addHandler,
  });

  const namedHooks = [
    'onMessage', 'onPrivateMessage', 'onGroupMessage', 'onNotice', 'onRequest',
    'onFriendRequest', 'onGroupRequest', 'onMetaEvent', 'onLifecycle',
    'onHeartbeat', 'onEvent', 'onError',
  ];
  for (const name of namedHooks) {
    const registrar = (handler) => addHandler(name, handler);
    registrarFunctions.set(name, registrar);
    // Keep this writable so a traditional `function onMessage(event) {}`
    // declaration is supported alongside onMessage(handler).
    Object.defineProperty(globalThis, name, {
      configurable: true,
      enumerable: true,
      writable: true,
      value: registrar,
    });
  }

  const errorShape = (error) => ({
    name: error && error.name ? String(error.name) : 'Error',
    message: error && error.message ? String(error.message) : String(error),
    stack: error && error.stack ? String(error.stack) : undefined,
  });

  const callErrorHandlers = (error, event, source) => {
    const payload = { error: errorShape(error), event, source };
    console.error(`[${source}]`, payload.error.stack || payload.error.message);
    const handlers = (registry.get('onError') || []).slice();
    const direct = globalThis.onError;
    if (typeof direct === 'function' && direct !== registrarFunctions.get('onError')) {
      handlers.push(direct);
    }
    for (const handler of handlers) {
      try {
        const result = handler(payload);
        if (result && typeof result.then === 'function') {
          result.catch((nested) =>
            console.error('[onError]', nested && nested.stack ? nested.stack : String(nested)));
        }
      } catch (nested) {
        console.error('[onError]', nested && nested.stack ? nested.stack : String(nested));
      }
    }
  };

  const invokeHandler = (handler, event, source) => {
    try {
      const result = handler(event);
      if (result && typeof result.then === 'function') {
        result.catch((error) => callErrorHandlers(error, event, source));
      }
    } catch (error) {
      callErrorHandlers(error, event, source);
    }
  };

  const invokeNamed = (name, event) => {
    const handlers = (registry.get(name) || []).slice();
    const direct = globalThis[name];
    if (typeof direct === 'function' && direct !== registrarFunctions.get(name)) handlers.push(direct);
    for (const handler of handlers) {
      invokeHandler(handler, event, name);
    }
  };

  const derive = (event) => {
    const postType = String(event.post_type || event.type || 'event');
    const detail = event.message_type || event.notice_type || event.request_type || event.meta_event_type;
    const aliases = new Set(['*', 'event', postType]);
    if (detail) {
      aliases.add(String(detail));
      aliases.add(`${postType}.${detail}`);
      aliases.add(`${postType}:${detail}`);
      aliases.add(`${detail}_${postType}`);
    }
    if (event.sub_type) {
      aliases.add(String(event.sub_type));
      aliases.add(`${postType}.${detail || 'event'}.${event.sub_type}`);
    }
    return { postType, detail: detail && String(detail), aliases };
  };

  Object.defineProperty(globalThis, '__onebotDispatch', {
    configurable: false,
    enumerable: false,
    writable: false,
    value: (eventJson) => {
      const event = JSON.parse(String(eventJson));
      const { postType, detail, aliases } = derive(event);
      for (const alias of aliases) {
        for (const handler of (registry.get(alias) || []).slice()) {
          invokeHandler(handler, event, `on(${alias})`);
        }
      }

      if (postType === 'message' || postType === 'message_sent') {
        invokeNamed('onMessage', event);
        if (detail === 'private') invokeNamed('onPrivateMessage', event);
        if (detail === 'group') invokeNamed('onGroupMessage', event);
      } else if (postType === 'notice') {
        invokeNamed('onNotice', event);
      } else if (postType === 'request') {
        invokeNamed('onRequest', event);
        if (detail === 'friend') invokeNamed('onFriendRequest', event);
        if (detail === 'group') invokeNamed('onGroupRequest', event);
      } else if (postType === 'meta_event') {
        invokeNamed('onMetaEvent', event);
        if (detail === 'lifecycle') invokeNamed('onLifecycle', event);
        if (detail === 'heartbeat') invokeNamed('onHeartbeat', event);
      }
      invokeNamed('onEvent', event);
    },
  });

  // The facades retain the only references. Do not leave bridge objects as
  // convenient globals for user code to inspect.
  try { delete globalThis.__botBridge; } catch (_ignored) {}
  try { delete globalThis.__consoleBridge; } catch (_ignored) {}
  try { delete globalThis.__httpBridge; } catch (_ignored) {}
  try { delete globalThis.__llmBridge; } catch (_ignored) {}
})();
