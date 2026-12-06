# Общее для артбордов макета M2 Android_block: страница, стикеры, телефонная рамка.
import json, os
OUT = os.path.join(os.path.dirname(__file__), '..', 'project')
ST = {
    '033': '/_blob/35d296cdf1cc5f43b6657f67f4ded155',
    '093': '/_blob/6a51452e30ff9e61384d3697ec372d86',
    '031': '/_blob/1aadb2e0ae43fffebdf2202103a44567',
    '048': '/_blob/deb3cb175ea8ca03017b9ab923ef1c8f',
    '104': '/_blob/9272c0ffc2c4d1dcb008d5a668d4cf08',
    '017': '/_blob/cb85fdc2c6163277c4bba1913d08ae8a',
}
FONTS = '<link rel="stylesheet" href="https://fonts.googleapis.com/css2?family=Rubik:wght@500;600;700;800;900&amp;family=Inter:wght@400;500;600;700;800&amp;display=swap">'


def page(name, title, body, w=390, h=844, link='#FFE066', hover='#FFFFFF'):
    props = json.dumps({'$preview': {'width': w, 'height': h}})
    html = f'''<!doctype html>
<html lang="ru">
<head>
<meta charset="utf-8">
<title>{title}</title>
<script src="./support.js"></script>
</head>
<body>
<x-dc>
<helmet>
{FONTS}
<style>
body{{margin:0}}
a{{color:{link}}}a:hover{{color:{hover}}}
button{{font-family:inherit}}
</style>
</helmet>
{body}
</x-dc>
<script type="text/x-dc" data-dc-script data-props='{props}'>
class Component extends DCLogic {{
renderVals() {{ return {{}}; }}
}}
</script>
</body>
</html>
'''
    with open(os.path.join(OUT, name), 'w', encoding='utf-8') as f:
        f.write(html)
    return name
