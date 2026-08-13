package ink.icoding.onebot.qqgui.persistence.mapper;

import ink.icoding.onebot.qqgui.persistence.entity.BotConversation;
import ink.icoding.smartmybatis.mapper.base.SmartMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

@Mapper
public interface BotConversationMapper extends SmartMapper<BotConversation> {
    @Update("UPDATE \"bot_conversation\" SET \"unread_count\"=0, \"updated_at\"=#{updatedAt} "
            + "WHERE \"id\"=#{id} AND \"bot_id\"=#{botId}")
    int markRead(@Param("id") long id, @Param("botId") long botId, @Param("updatedAt") long updatedAt);
}
