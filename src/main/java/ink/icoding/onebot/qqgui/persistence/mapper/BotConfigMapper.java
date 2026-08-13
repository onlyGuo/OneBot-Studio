package ink.icoding.onebot.qqgui.persistence.mapper;

import ink.icoding.onebot.qqgui.persistence.entity.BotConfig;
import ink.icoding.smartmybatis.mapper.base.SmartMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

@Mapper
public interface BotConfigMapper extends SmartMapper<BotConfig> {
    @Update("UPDATE \"bot_config\" SET \"self_id\"=#{selfId}, \"nickname\"=#{nickname}, "
            + "\"last_connected_at\"=#{connectedAt}, \"updated_at\"=#{updatedAt} WHERE \"id\"=#{id}")
    int updateRuntimeIdentity(@Param("id") long id, @Param("selfId") long selfId,
                              @Param("nickname") String nickname, @Param("connectedAt") long connectedAt,
                              @Param("updatedAt") long updatedAt);

    @Update("UPDATE \"bot_config\" SET \"last_message_at\"=#{messageAt}, \"updated_at\"=#{updatedAt} "
            + "WHERE \"id\"=#{id}")
    int updateLastMessageAt(@Param("id") long id, @Param("messageAt") long messageAt,
                            @Param("updatedAt") long updatedAt);

    @Update("UPDATE \"bot_config\" SET \"auto_connect\"=#{autoConnect}, \"updated_at\"=#{updatedAt} "
            + "WHERE \"id\"=#{id}")
    int updateAutoConnect(@Param("id") long id, @Param("autoConnect") boolean autoConnect,
                          @Param("updatedAt") long updatedAt);
}
