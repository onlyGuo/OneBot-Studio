// Ctrl/Cmd+S 保存并热更新。脚本运行在当前 Bot 的隔离单线程环境中。

onMessage((event) => {
  console.debug('message', event.message_type, event.user_id, event.raw_message);
});

onFriendRequest((event) => {
  console.info('收到好友请求', event.user_id, event.comment || '');
  // approveFriendRequest(event.flag, true, '由管理端脚本自动通过');
});

onGroupRequest((event) => {
  console.info('收到群请求', event.group_id, event.sub_type, event.comment || '');
  // approveGroupRequest(event.flag, event.sub_type, true);
});

onError(({ source, error }) => {
  console.error('脚本处理器异常', source, error.message);
});
