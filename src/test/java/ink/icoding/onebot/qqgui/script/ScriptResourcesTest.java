package ink.icoding.onebot.qqgui.script;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertTrue;

class ScriptResourcesTest {

    @Test
    void shipsEditorDefinitionHelpAndBootstrap() {
        ScriptResources resources = new ScriptResources();
        assertTrue(resources.definition("en-US").contains("interface OneBotApi"));
        assertTrue(resources.definition("en-US").contains("Listen for group join and invitation requests."));
        assertTrue(resources.definition("zh-CN").contains("监听加群申请和群邀请事件。"));
        assertTrue(resources.definition("zh-CN").contains("调用 OneBot 动作 `getGroupList`"));
        assertTrue(resources.definition("en-US").contains("Listen for all private and group messages."));
        assertTrue(resources.definition("zh-CN").contains("收到消息的纯文本表示。"));
        assertTrue(resources.definition("zh-CN").contains("监听所有私聊和群聊消息。"));
        assertTrue(resources.preferredLanguage("zh-Hans-CN,zh;q=0.9").equals("zh-CN"));
        assertTrue(resources.preferredLanguage("en-US,en;q=0.9").equals("en"));
        assertTrue(resources.help().contains("OneBot 事件脚本指南"));
        assertTrue(resources.bootstrap().contains("__onebotDispatch"));
        assertTrue(resources.defaultScript().contains("onMessage"));
    }
}
