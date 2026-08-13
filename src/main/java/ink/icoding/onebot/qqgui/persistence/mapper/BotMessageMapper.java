package ink.icoding.onebot.qqgui.persistence.mapper;

import ink.icoding.onebot.qqgui.persistence.entity.BotMessage;
import ink.icoding.smartmybatis.mapper.base.SmartMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

@Mapper
public interface BotMessageMapper extends SmartMapper<BotMessage> {
    @Update("UPDATE \"bot_message\" SET \"recalled\"=TRUE WHERE \"bot_id\"=#{botId} "
            + "AND \"protocol_message_id\"=#{messageId}")
    int markRecalled(@Param("botId") long botId, @Param("messageId") long messageId);
}
