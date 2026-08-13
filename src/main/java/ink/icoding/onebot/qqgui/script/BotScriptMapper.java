package ink.icoding.onebot.qqgui.script;

import ink.icoding.smartmybatis.mapper.base.SmartMapper;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface BotScriptMapper extends SmartMapper<BotScriptRecord> {

    /**
     * SmartMybatis 3.0.1's inherited insert provider does not bind an INPUT
     * primary key correctly. Keep this explicit until that upstream path is
     * fixed; bot_id is the intentional, caller-supplied primary key.
     */
    @Insert("""
            INSERT INTO "bot_script" (
                "bot_id", "draft_code", "active_code", "enabled",
                "active_version", "last_error", "updated_at", "activated_at"
            ) VALUES (
                #{record.botId}, #{record.draftCode}, #{record.activeCode}, #{record.enabled},
                #{record.activeVersion}, #{record.lastError,jdbcType=VARCHAR},
                #{record.updatedAt}, #{record.activatedAt}
            )
            """)
    int insertScript(@Param("record") BotScriptRecord record);
}
