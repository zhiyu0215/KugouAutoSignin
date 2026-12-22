"""Check the reflected 5.3.4 host methods and the packaged Xposed entry point."""
import argparse
import re
import struct
import zipfile


def uleb(data, offset):
    value = shift = 0
    while True:
        byte = data[offset]
        offset += 1
        value |= (byte & 127) << shift
        if byte < 128:
            return value, offset
        shift += 7


def definitions(data, owners):
    def pair(offset):
        return struct.unpack_from('<II', data, offset)

    count, offset = pair(56)
    strings = []
    for index in range(count):
        start = struct.unpack_from('<I', data, offset + 4 * index)[0]
        _, start = uleb(data, start)
        strings.append(data[start:data.index(0, start)].decode('utf-8', 'replace'))
    count, offset = pair(64)
    types = [strings[struct.unpack_from('<I', data, offset + 4 * i)[0]] for i in range(count)]
    _, proto_offset = pair(72)
    _, method_offset = pair(88)
    count, offset = pair(96)
    result = {}
    for index in range(count):
        fields = struct.unpack_from('<8I', data, offset + index * 32)
        owner = types[fields[0]]
        if owners is not None and owner not in owners:
            continue
        result[owner] = set()
        pos = fields[6]
        if not pos:
            continue
        counts = []
        for _ in range(4):
            value, pos = uleb(data, pos)
            counts.append(value)
        for _ in range(counts[0] + counts[1]):
            _, pos = uleb(data, pos)
            _, pos = uleb(data, pos)
        for size in counts[2:]:
            method_index = 0
            for _ in range(size):
                diff, pos = uleb(data, pos)
                method_index += diff
                _, pos = uleb(data, pos)
                _, pos = uleb(data, pos)
                _, proto, name = struct.unpack_from('<HHI', data, method_offset + method_index * 8)
                _, ret, params = struct.unpack_from('<III', data, proto_offset + proto * 12)
                arguments = []
                if params:
                    length = struct.unpack_from('<I', data, params)[0]
                    arguments = [types[struct.unpack_from('<H', data, params + 4 + 2 * i)[0]] for i in range(length)]
                result[owner].add(strings[name] + '(' + ''.join(arguments) + ')' + types[ret])
    return result


# 5.3.4 (11640) 起账号环境类由 com.kugou.common.environment.a 迁移到 hx.a，方法名不变。
# 这里保留旧类名作为兼容候选，两个里有一个满足即可。
ACCOUNT_OWNERS = ('Lhx/a;', 'Lcom/kugou/common/environment/a;')
ACCOUNT_METHODS = {'V0()J', 'M0()Ljava/lang/String;'}

EXPECTED = {
    'Lcom/kugou/common/network/y;': {'d(Ljava/util/Map;Ljava/lang/String;)Ljava/util/Map;'},
    'Lretrofit2/w$b;': {
        '<init>()V', 'n(Ljava/lang/String;)Lretrofit2/w$b;',
        'o([Ljava/lang/String;)Lretrofit2/w$b;', 'm()Lretrofit2/w$b;', 'e()Lretrofit2/w;'
    },
    'Lretrofit2/w;': {'c(Ljava/lang/Class;)Ljava/lang/Object;'},
    'Lretrofit2/Call;': {'execute()Lretrofit2/v;'},
    'Lretrofit2/v;': {'f()Z', 'b()I', 'a()Ljava/lang/Object;', 'd()Lokhttp3/ResponseBody;'},
    'Lcom/kugou/android/app/home/channel/protocol/IChannelCommonService;': {
        'post3(Ljava/util/Map;Lokhttp3/RequestBody;)Lretrofit2/Call;'
    },
    'Lokhttp3/RequestBody;': {'create(Lokhttp3/MediaType;Ljava/lang/String;)Lokhttp3/RequestBody;'},
    'Lokhttp3/ResponseBody;': {'string()Ljava/lang/String;', 'close()V'},
    'Lcom/kugou/android/setting/activity/SettingFragment;': {'onCreate(Landroid/os/Bundle;)V'},
    'Lcom/kugou/framework/setting/preference/Preference;': {
        '<init>(Landroid/content/Context;)V', 'r0(Ljava/lang/CharSequence;)V',
        'p0(Ljava/lang/CharSequence;)V', 'm0(I)V',
        'l0(Lcom/kugou/framework/setting/preference/Preference$OnPreferenceClickListener;)V'
    },
    'Lcom/kugou/framework/setting/preference/PreferenceFragment;': {
        'getPreferenceScreen()Lcom/kugou/framework/setting/preference/PreferenceScreen;'
    },
    'Lcom/kugou/framework/setting/preference/PreferenceGroup;': {
        'z0(Lcom/kugou/framework/setting/preference/Preference;)Z'
    },
    'Lcom/kugou/framework/setting/preference/Preference$OnPreferenceClickListener;': {
        'onPreferenceClick(Lcom/kugou/framework/setting/preference/Preference;)Z'
    }
}


def scan(path, owners):
    found = {}
    with zipfile.ZipFile(path) as apk:
        for name in apk.namelist():
            if re.fullmatch(r'classes\d*\.dex', name):
                found.update(definitions(apk.read(name), owners))
    return found


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--host', default='base.apk')
    parser.add_argument('--module', default='dist/KugouAutoSignin-1.0.1.apk')
    args = parser.parse_args()
    owners = set(EXPECTED) | set(ACCOUNT_OWNERS)
    host = scan(args.host, owners)
    missing = []
    if not any(ACCOUNT_METHODS <= host.get(owner, set()) for owner in ACCOUNT_OWNERS):
        missing.append(' / '.join(ACCOUNT_OWNERS) + ' -> ' + ', '.join(sorted(ACCOUNT_METHODS)))
    for owner, signatures in EXPECTED.items():
        missing.extend(owner + ' -> ' + name for name in sorted(signatures - host.get(owner, set())))
    if missing:
        raise SystemExit('Missing host definitions:\n' + '\n'.join(missing))
    print('Host contract: %d reflected methods verified' % (
        sum(map(len, EXPECTED.values())) + len(ACCOUNT_METHODS)))
    with zipfile.ZipFile(args.module) as apk:
        entry = apk.read('assets/xposed_init').decode().strip()
        assert entry == 'com.kugou.autosignin.MainHook', entry
        assert 'AndroidManifest.xml' in apk.namelist()
    module = scan(args.module, None)
    assert 'Lcom/kugou/autosignin/MainHook;' in module
    assert 'Lcom/kugou/autosignin/SignPolicy;' in module
    assert not any(owner.startswith('Lde/robv/android/xposed/') for owner in module)
    print('Module packaging: entry, implementation classes, compileOnly Xposed API verified')


if __name__ == '__main__':
    main()
