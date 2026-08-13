/**
 * OneBot Studio script API (OneBot 11).
 *
 * All methods are synchronous because each bot owns a single script thread.
 * A method returns the `data` field of the OneBot action response and throws on
 * timeout, transport failure, or a non-zero OneBot retcode.
 */

type OneBotId = number | string;
type JsonPrimitive = string | number | boolean | null;
type JsonValue = JsonPrimitive | JsonObject | JsonValue[];
interface JsonObject { [key: string]: JsonValue | undefined }
type Unsubscribe = () => void;

interface HttpRequestOptions {
  url: string;
  method?: string;
  headers?: Record<string, string>;
  body?: string | JsonValue;
  timeoutMs?: number;
  mode?: 'sse' | 'lines' | 'json-lines' | 'ndjson' | 'raw';
}
interface HttpResponse<T = JsonValue | string> {
  status: number; ok: boolean; headers: Record<string, string[]>; url: string;
  body: T; text: string;
}
interface HttpStreamEvent { data: JsonValue | string; text: string; id?: string; event?: string; retry?: number }
interface HttpStreamResult { status: number; ok: boolean; headers: Record<string, string[]>; url: string; eventCount: number }
interface HttpApi {
  request<T = JsonValue | string>(options: HttpRequestOptions): HttpResponse<T>;
  get<T = JsonValue | string>(url: string, options?: Omit<HttpRequestOptions, 'url' | 'method'>): HttpResponse<T>;
  post<T = JsonValue | string>(url: string, body?: JsonValue | string, options?: Omit<HttpRequestOptions, 'url' | 'method' | 'body'>): HttpResponse<T>;
  stream(options: HttpRequestOptions, callback: (event: HttpStreamEvent) => void): HttpStreamResult;
  sse(url: string, callback: (event: HttpStreamEvent) => void, options?: Omit<HttpRequestOptions, 'url' | 'mode'>): HttpStreamResult;
}
interface LlmConfig { configured: boolean; type: 'OpenAI' | 'OpenAIResponse' | 'Anthropic'; baseUrl: string; model: string; thinkingEnabled: boolean | 'default' }
interface LlmApi {
  config(): LlmConfig;
  ask(prompt: string): string;
  createSession(options?: { name?: string; description?: string }): string;
  chat(sessionId: string, prompt: string): string;
  closeSession(sessionId: string): boolean;
}
declare const http: HttpApi;
declare const llm: LlmApi;

interface TextSegment { type: 'text'; data: { text: string } }
interface FaceSegment { type: 'face'; data: { id: string } }
interface ImageSegment {
  type: 'image';
  data: { file: string; type?: 'flash'; url?: string; cache?: 0 | 1; proxy?: 0 | 1; timeout?: number };
}
interface RecordSegment {
  type: 'record';
  data: { file: string; magic?: 0 | 1; url?: string; cache?: 0 | 1; proxy?: 0 | 1; timeout?: number };
}
interface VideoSegment {
  type: 'video';
  data: { file: string; url?: string; cache?: 0 | 1; proxy?: 0 | 1; timeout?: number };
}
interface AtSegment { type: 'at'; data: { qq: OneBotId | 'all' } }
interface RpsSegment { type: 'rps'; data: Record<string, never> }
interface DiceSegment { type: 'dice'; data: Record<string, never> }
interface ShakeSegment { type: 'shake'; data: Record<string, never> }
interface PokeSegment { type: 'poke'; data: { type: string; id: string } }
interface AnonymousSegment { type: 'anonymous'; data: { ignore?: 0 | 1 } }
interface ShareSegment { type: 'share'; data: { url: string; title: string; content?: string; image?: string } }
interface ContactSegment { type: 'contact'; data: { type: 'qq' | 'group'; id: OneBotId } }
interface LocationSegment { type: 'location'; data: { lat: string; lon: string; title?: string; content?: string } }
interface MusicSegment {
  type: 'music';
  data: { type: 'qq' | '163' | 'xm'; id: string } | {
    type: 'custom'; url: string; audio: string; title: string; content?: string; image?: string;
  };
}
interface ReplySegment { type: 'reply'; data: { id: OneBotId } }
interface ForwardSegment { type: 'forward'; data: { id: string } }
interface NodeSegment {
  type: 'node';
  data: { id: string } | { user_id: OneBotId; nickname: string; content: OneBotMessage };
}
interface XmlSegment { type: 'xml'; data: { data: string } }
interface JsonSegment { type: 'json'; data: { data: string } }
interface UnknownSegment { type: string; data: Record<string, JsonValue | undefined> }

type MessageSegment =
  | TextSegment | FaceSegment | ImageSegment | RecordSegment | VideoSegment | AtSegment
  | RpsSegment | DiceSegment | ShakeSegment | PokeSegment | AnonymousSegment | ShareSegment
  | ContactSegment | LocationSegment | MusicSegment | ReplySegment | ForwardSegment
  | NodeSegment | XmlSegment | JsonSegment | UnknownSegment;
type OneBotMessage = string | MessageSegment[];

interface BaseEvent extends JsonObject {
  /** {{doc.eventTime}} */
  time: number;
  /** {{doc.selfId}} */
  self_id: OneBotId;
  /** {{doc.postType}} */
  post_type: 'message' | 'message_sent' | 'notice' | 'request' | 'meta_event' | string;
}
interface PrivateSender extends JsonObject { user_id: OneBotId; nickname?: string; sex?: 'male' | 'female' | 'unknown'; age?: number }
interface GroupSender extends PrivateSender {
  card?: string;
  area?: string;
  level?: string;
  role?: 'owner' | 'admin' | 'member';
  title?: string;
}
interface MessageEventBase extends BaseEvent {
  post_type: 'message' | 'message_sent';
  /** {{doc.messageType}} */
  message_type: 'private' | 'group';
  sub_type: string;
  /** {{doc.messageId}} */
  message_id: OneBotId;
  /** {{doc.userId}} */
  user_id: OneBotId;
  /** {{doc.message}} */
  message: MessageSegment[] | string;
  /** {{doc.rawMessage}} */
  raw_message: string;
  font: number;
  /** {{doc.sender}} */
  sender: PrivateSender | GroupSender;
}
interface PrivateMessageEvent extends MessageEventBase {
  message_type: 'private';
  sub_type: 'friend' | 'group' | 'other' | string;
  sender: PrivateSender;
  target_id?: OneBotId;
}
interface GroupMessageEvent extends MessageEventBase {
  message_type: 'group';
  sub_type: 'normal' | 'anonymous' | 'notice' | string;
  /** {{doc.groupId}} */
  group_id: OneBotId;
  anonymous?: { id: OneBotId; name: string; flag: string } | null;
  sender: GroupSender;
}
type OneBotMessageEvent = PrivateMessageEvent | GroupMessageEvent;

interface NoticeEvent extends BaseEvent {
  post_type: 'notice';
  notice_type: string;
  sub_type?: string;
  user_id?: OneBotId;
  operator_id?: OneBotId;
  group_id?: OneBotId;
  message_id?: OneBotId;
  target_id?: OneBotId;
  honor_type?: 'talkative' | 'performer' | 'emotion' | string;
  duration?: number;
  file?: { id: string; name: string; size: number; busid: number; url?: string };
  client?: { app_id: number; device_name: string; device_kind: string };
}
interface FriendRequestEvent extends BaseEvent {
  post_type: 'request';
  request_type: 'friend';
  user_id: OneBotId;
  comment: string;
  flag: string;
}
interface GroupRequestEvent extends BaseEvent {
  post_type: 'request';
  request_type: 'group';
  sub_type: 'add' | 'invite' | string;
  group_id: OneBotId;
  user_id: OneBotId;
  comment: string;
  flag: string;
}
type RequestEvent = FriendRequestEvent | GroupRequestEvent;
interface LifecycleEvent extends BaseEvent {
  post_type: 'meta_event';
  meta_event_type: 'lifecycle';
  sub_type: 'enable' | 'disable' | 'connect' | string;
}
interface HeartbeatEvent extends BaseEvent {
  post_type: 'meta_event';
  meta_event_type: 'heartbeat';
  interval: number;
  status: OneBotStatus;
}
type MetaEvent = LifecycleEvent | HeartbeatEvent;
type OneBotEvent = OneBotMessageEvent | NoticeEvent | RequestEvent | MetaEvent | BaseEvent;

interface ScriptErrorEvent {
  error: { name: string; message: string; stack?: string };
  event: OneBotEvent;
  source: string;
}

interface MessageReceipt extends JsonObject { message_id: OneBotId }
interface LoginInfo extends JsonObject { user_id: OneBotId; nickname: string }
interface StrangerInfo extends LoginInfo { sex: 'male' | 'female' | 'unknown'; age: number; qid?: string; level?: number; login_days?: number }
interface FriendInfo extends JsonObject { user_id: OneBotId; nickname: string; remark: string }
interface GroupInfo extends JsonObject { group_id: OneBotId; group_name: string; member_count: number; max_member_count: number; group_memo?: string; group_create_time?: number; group_level?: number }
interface GroupMemberInfo extends JsonObject {
  group_id: OneBotId; user_id: OneBotId; nickname: string; card: string; sex: 'male' | 'female' | 'unknown';
  age: number; area: string; join_time: number; last_sent_time: number; level: string;
  role: 'owner' | 'admin' | 'member'; unfriendly: boolean; title: string; title_expire_time: number;
  card_changeable: boolean; shut_up_timestamp?: number;
}
interface OneBotStatus extends JsonObject { online?: boolean; good?: boolean; stat?: JsonObject }
interface OneBotVersionInfo extends JsonObject { app_name?: string; app_version?: string; protocol_version?: string; coolq_edition?: string; coolq_directory?: string; plugin_version?: string; plugin_build_number?: number; plugin_build_configuration?: string }
interface StoredMessage extends JsonObject {
  time: number; message_type: 'private' | 'group'; message_id: OneBotId; real_id?: number;
  sender: PrivateSender | GroupSender; message: MessageSegment[];
}

interface SendPrivateMessageParams extends JsonObject { user_id: OneBotId; message: OneBotMessage; auto_escape?: boolean }
interface SendGroupMessageParams extends JsonObject { group_id: OneBotId; message: OneBotMessage; auto_escape?: boolean }
interface SendMessageParams extends JsonObject { message_type?: 'private' | 'group'; user_id?: OneBotId; group_id?: OneBotId; message: OneBotMessage; auto_escape?: boolean }

interface OneBotApi {
  /** {{doc.botId}} */
  readonly id: number;

  /** {{doc.call}} */
  call<T = JsonValue>(action: string, params?: JsonObject): T;
  /** {{doc.emit}} */
  emit(type: string, payload?: JsonValue): void;

  /** {{doc.sendPrivateMessage}} */
  sendPrivateMessage(userId: OneBotId, message: OneBotMessage, autoEscape?: boolean): MessageReceipt;
  /** {{doc.sendGroupMessage}} */
  sendGroupMessage(groupId: OneBotId, message: OneBotMessage, autoEscape?: boolean): MessageReceipt;
  /** {{doc.sendMessage}} */
  sendMessage(messageType: 'private' | 'group', targetId: OneBotId, message: OneBotMessage, autoEscape?: boolean): MessageReceipt;
  /** {{doc.deleteMessage}} */
  deleteMessage(messageId: OneBotId): JsonObject;
  /** {{doc.getMessage}} */
  getMessage(messageId: OneBotId): StoredMessage;
  sendLikeTo(userId: OneBotId, times?: number): JsonObject;
  kickGroupMember(groupId: OneBotId, userId: OneBotId, rejectAddRequest?: boolean): JsonObject;
  banGroupMember(groupId: OneBotId, userId: OneBotId, duration?: number): JsonObject;
  setGroupMuteAll(groupId: OneBotId, enable?: boolean): JsonObject;
  setGroupAdministrator(groupId: OneBotId, userId: OneBotId, enable?: boolean): JsonObject;
  setGroupMemberCard(groupId: OneBotId, userId: OneBotId, card?: string): JsonObject;
  approveFriendRequest(flag: string, approve?: boolean, remark?: string): JsonObject;
  approveGroupRequest(flag: string, subType: 'add' | 'invite' | string, approve?: boolean, reason?: string): JsonObject;

  sendPrivateMsg(params: SendPrivateMessageParams): MessageReceipt;
  sendGroupMsg(params: SendGroupMessageParams): MessageReceipt;
  sendMsg(params: SendMessageParams): MessageReceipt;
  deleteMsg(params: { message_id: OneBotId }): JsonObject;
  getMsg(params: { message_id: OneBotId }): StoredMessage;
  getForwardMsg(params: { id: string; message_id?: OneBotId }): { messages: MessageSegment[] } & JsonObject;
  sendLike(params: { user_id: OneBotId; times?: number }): JsonObject;

  setGroupKick(params: { group_id: OneBotId; user_id: OneBotId; reject_add_request?: boolean }): JsonObject;
  setGroupBan(params: { group_id: OneBotId; user_id: OneBotId; duration?: number }): JsonObject;
  setGroupAnonymousBan(params: { group_id: OneBotId; anonymous?: JsonObject; anonymous_flag?: string; duration?: number }): JsonObject;
  setGroupWholeBan(params: { group_id: OneBotId; enable?: boolean }): JsonObject;
  setGroupAdmin(params: { group_id: OneBotId; user_id: OneBotId; enable?: boolean }): JsonObject;
  setGroupAnonymous(params: { group_id: OneBotId; enable?: boolean }): JsonObject;
  setGroupCard(params: { group_id: OneBotId; user_id: OneBotId; card?: string }): JsonObject;
  setGroupName(params: { group_id: OneBotId; group_name: string }): JsonObject;
  setGroupLeave(params: { group_id: OneBotId; is_dismiss?: boolean }): JsonObject;
  setGroupSpecialTitle(params: { group_id: OneBotId; user_id: OneBotId; special_title?: string; duration?: number }): JsonObject;

  setFriendAddRequest(params: { flag: string; approve?: boolean; remark?: string }): JsonObject;
  setGroupAddRequest(params: { flag: string; sub_type: 'add' | 'invite' | string; approve?: boolean; reason?: string }): JsonObject;

  getLoginInfo(params?: JsonObject): LoginInfo;
  getStrangerInfo(params: { user_id: OneBotId; no_cache?: boolean }): StrangerInfo;
  getFriendList(params?: JsonObject): FriendInfo[];
  getGroupInfo(params: { group_id: OneBotId; no_cache?: boolean }): GroupInfo;
  getGroupList(params?: { no_cache?: boolean }): GroupInfo[];
  getGroupMemberInfo(params: { group_id: OneBotId; user_id: OneBotId; no_cache?: boolean }): GroupMemberInfo;
  getGroupMemberList(params: { group_id: OneBotId; no_cache?: boolean }): GroupMemberInfo[];
  getGroupHonorInfo(params: { group_id: OneBotId; type: 'talkative' | 'performer' | 'legend' | 'strong_newbie' | 'emotion' | 'all' }): JsonObject;

  getCookies(params?: { domain?: string }): { cookies: string };
  getCsrfToken(params?: JsonObject): { token: number };
  getCredentials(params?: { domain?: string }): { cookies: string; csrf_token: number };
  getRecord(params: { file: string; out_format: 'mp3' | 'amr' | 'wma' | 'm4a' | 'spx' | 'ogg' | 'wav' | 'flac' }): { file: string };
  getImage(params: { file: string }): { file: string };
  canSendImage(params?: JsonObject): { yes: boolean };
  canSendRecord(params?: JsonObject): { yes: boolean };
  getStatus(params?: JsonObject): OneBotStatus;
  getVersionInfo(params?: JsonObject): OneBotVersionInfo;
  setRestart(params?: { delay?: number }): JsonObject;
  cleanCache(params?: JsonObject): JsonObject;

  markMsgAsRead(params: { message_id: OneBotId }): JsonObject;
  getGroupMsgHistory(params: { group_id: OneBotId; message_seq?: number; count?: number; reverse_order?: boolean }): { messages: StoredMessage[] } & JsonObject;
  sendPrivateForwardMsg(params: { user_id: OneBotId; messages: NodeSegment[] }): MessageReceipt;
  sendGroupForwardMsg(params: { group_id: OneBotId; messages: NodeSegment[] }): MessageReceipt;
  getGroupSystemMsg(params?: JsonObject): JsonObject;
  getEssenceMsgList(params: { group_id: OneBotId }): JsonObject[];
  setEssenceMsg(params: { message_id: OneBotId }): JsonObject;
  deleteEssenceMsg(params: { message_id: OneBotId }): JsonObject;
  getUnidirectionalFriendList(params?: JsonObject): FriendInfo[];
  deleteFriend(params: { user_id: OneBotId }): JsonObject;
  setFriendRemark(params: { user_id: OneBotId; remark: string }): JsonObject;
  getOnlineClients(params?: { no_cache?: boolean }): { clients: JsonObject[] };
  getGroupAtAllRemain(params: { group_id: OneBotId }): { can_at_all: boolean; remain_at_all_count_for_group: number; remain_at_all_count_for_uin: number };

  getGroupFileSystemInfo(params: { group_id: OneBotId }): JsonObject;
  getGroupRootFiles(params: { group_id: OneBotId }): JsonObject;
  getGroupFilesByFolder(params: { group_id: OneBotId; folder_id: string }): JsonObject;
  getGroupFileUrl(params: { group_id: OneBotId; file_id: string; busid: number }): { url: string };
  uploadGroupFile(params: { group_id: OneBotId; file: string; name: string; folder?: string }): JsonObject;
  deleteGroupFile(params: { group_id: OneBotId; file_id: string; busid: number }): JsonObject;
  createGroupFileFolder(params: { group_id: OneBotId; name: string; parent_id?: string }): JsonObject;
  deleteGroupFolder(params: { group_id: OneBotId; folder_id: string }): JsonObject;
  uploadPrivateFile(params: { user_id: OneBotId; file: string; name: string }): JsonObject;
  downloadFile(params: { url: string; thread_count?: number; headers?: string | string[] }): { file: string };

  getModelShow(params: { model: string }): JsonObject;
  setModelShow(params: { model: string; model_show: string }): JsonObject;
  setQqProfile(params: { nickname?: string; company?: string; email?: string; college?: string; personal_note?: string }): JsonObject;
  getGuildServiceProfile(params?: JsonObject): JsonObject;
  getGuildList(params?: JsonObject): JsonObject[];
  getGuildMetaByGuest(params: { guild_id: string }): JsonObject;
  getGuildChannelList(params: { guild_id: string; no_cache?: boolean }): JsonObject[];
  getGuildMemberList(params: { guild_id: string; next_token?: string }): JsonObject;
  getGuildMemberProfile(params: { guild_id: string; user_id: string }): JsonObject;
  sendGuildChannelMsg(params: { guild_id: string; channel_id: string; message: OneBotMessage }): MessageReceipt;
  getTopicChannelFeeds(params: { guild_id: string; channel_id: string }): JsonObject;
  createGuildRole(params: { guild_id: string; name: string; color?: number; independent?: boolean; initial_users?: string[] }): JsonObject;
  deleteGuildRole(params: { guild_id: string; role_id: string }): JsonObject;
  setGuildMemberRole(params: { guild_id: string; set?: boolean; role_id: string; users: string[] }): JsonObject;
  updateGuildRole(params: { guild_id: string; role_id: string; name?: string; color?: number; independent?: boolean }): JsonObject;
  getGuildRoles(params: { guild_id: string }): JsonObject[];
  getGroupNotice(params: { group_id: OneBotId }): JsonObject[];
  sendGroupNotice(params: { group_id: OneBotId; content: string; image?: string }): JsonObject;
  getWordSlices(params: { content: string }): { slices: string[] };
  ocrImage(params: { image: string }): JsonObject;
  checkUrlSafely(params: { url: string }): { level: 1 | 2 | 3 };
  getVipInfo(params: { user_id: OneBotId }): JsonObject;
}

/** {{doc.bot}} */
declare const bot: OneBotApi;

/** {{doc.sendPrivateMessage}} */
declare function sendPrivateMessage(userId: OneBotId, message: OneBotMessage, autoEscape?: boolean): MessageReceipt;
/** {{doc.sendGroupMessage}} */
declare function sendGroupMessage(groupId: OneBotId, message: OneBotMessage, autoEscape?: boolean): MessageReceipt;
/** {{doc.sendMessage}} */
declare function sendMessage(messageType: 'private' | 'group', targetId: OneBotId, message: OneBotMessage, autoEscape?: boolean): MessageReceipt;
/** {{doc.deleteMessage}} */
declare function deleteMessage(messageId: OneBotId): JsonObject;
/** {{doc.getMessage}} */
declare function getMessage(messageId: OneBotId): StoredMessage;
/** {{doc.sendLike}} */
declare function sendLike(userId: OneBotId, times?: number): JsonObject;
/** {{doc.kickGroupMember}} */
declare function kickGroupMember(groupId: OneBotId, userId: OneBotId, rejectAddRequest?: boolean): JsonObject;
/** {{doc.banGroupMember}} */
declare function banGroupMember(groupId: OneBotId, userId: OneBotId, duration?: number): JsonObject;
/** {{doc.approveFriendRequest}} */
declare function approveFriendRequest(flag: string, approve?: boolean, remark?: string): JsonObject;
/** {{doc.approveGroupRequest}} */
declare function approveGroupRequest(flag: string, subType: 'add' | 'invite' | string, approve?: boolean, reason?: string): JsonObject;

interface OneBotEventMap {
  '*': OneBotEvent;
  event: OneBotEvent;
  message: OneBotMessageEvent;
  private: PrivateMessageEvent;
  private_message: PrivateMessageEvent;
  'message.private': PrivateMessageEvent;
  group_message: GroupMessageEvent;
  'message.group': GroupMessageEvent;
  notice: NoticeEvent;
  request: RequestEvent;
  friend: FriendRequestEvent;
  friend_request: FriendRequestEvent;
  'request.friend': FriendRequestEvent;
  group_request: GroupRequestEvent;
  'request.group': GroupRequestEvent;
  meta_event: MetaEvent;
  lifecycle: LifecycleEvent;
  heartbeat: HeartbeatEvent;
}

/** {{doc.on}} */
declare function on<K extends keyof OneBotEventMap>(type: K, handler: (event: OneBotEventMap[K]) => void | Promise<void>): Unsubscribe;
declare function on(type: string, handler: (event: OneBotEvent) => void | Promise<void>): Unsubscribe;
/** {{doc.onMessage}} */
declare function onMessage(handler: (event: OneBotMessageEvent) => void | Promise<void>): Unsubscribe;
/** {{doc.onPrivateMessage}} */
declare function onPrivateMessage(handler: (event: PrivateMessageEvent) => void | Promise<void>): Unsubscribe;
/** {{doc.onGroupMessage}} */
declare function onGroupMessage(handler: (event: GroupMessageEvent) => void | Promise<void>): Unsubscribe;
/** {{doc.onNotice}} */
declare function onNotice(handler: (event: NoticeEvent) => void | Promise<void>): Unsubscribe;
/** {{doc.onRequest}} */
declare function onRequest(handler: (event: RequestEvent) => void | Promise<void>): Unsubscribe;
/** {{doc.onFriendRequest}} */
declare function onFriendRequest(handler: (event: FriendRequestEvent) => void | Promise<void>): Unsubscribe;
/** {{doc.onGroupRequest}} */
declare function onGroupRequest(handler: (event: GroupRequestEvent) => void | Promise<void>): Unsubscribe;
/** {{doc.onMetaEvent}} */
declare function onMetaEvent(handler: (event: MetaEvent) => void | Promise<void>): Unsubscribe;
/** {{doc.onLifecycle}} */
declare function onLifecycle(handler: (event: LifecycleEvent) => void | Promise<void>): Unsubscribe;
/** {{doc.onHeartbeat}} */
declare function onHeartbeat(handler: (event: HeartbeatEvent) => void | Promise<void>): Unsubscribe;
/** {{doc.onEvent}} */
declare function onEvent(handler: (event: OneBotEvent) => void | Promise<void>): Unsubscribe;
/** {{doc.onError}} */
declare function onError(handler: (event: ScriptErrorEvent) => void | Promise<void>): Unsubscribe;
