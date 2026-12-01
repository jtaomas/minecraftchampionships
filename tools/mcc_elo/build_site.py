"""Writes plugins/MinecraftMondayCore/results/elo.html (glenaven.com/elo.html) from board.html, the artifact version."""
import os
HERE = os.path.dirname(os.path.abspath(__file__))
OUT = os.path.join(HERE, '..', '..', 'plugins', 'MinecraftMondayCore', 'results', 'elo.html')
s = open(os.path.join(HERE, 'board.html'), encoding='utf-8').read()
head = ('<!doctype html>\n<html lang="en">\n<head>\n<meta charset="utf-8">\n'
        '<meta name="viewport" content="width=device-width,initial-scale=1,viewport-fit=cover">\n'
        '<link rel="icon" type="image/png" href="icons/favicon.png">\n')
i = s.index('</style>') + len('</style>')
page = head + s[:i] + '\n</head>\n<body>\n' + s[i:] + '\n</body>\n</html>\n'
page = page.replace('<title>MCC Team Balancer</title>', '<title>MCC ELO</title>')
open(OUT, 'w', encoding='utf-8', newline='').write(page)
print('wrote', os.path.abspath(OUT))
