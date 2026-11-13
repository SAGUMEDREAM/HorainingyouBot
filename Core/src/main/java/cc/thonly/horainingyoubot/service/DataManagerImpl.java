package cc.thonly.horainingyoubot.service;

import org.springframework.stereotype.Service;

/**
 * {@code data/} 目录的读写入口。
 *
 * <p>实现已抽取到 {@link LocalFileStore}，此处仅绑定根目录。</p>
 */
@Service
public class DataManagerImpl extends LocalFileStore {

    public DataManagerImpl() {
        super("./data");
    }
}
