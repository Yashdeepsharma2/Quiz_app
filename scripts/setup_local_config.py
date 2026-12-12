"""Create missing local configuration without replacing existing files or secrets."""
import json
from pathlib import Path
import os

ROOT = Path(__file__).resolve().parents[1]


def create(name, text):
    try:
        with (ROOT / name).open('x', encoding='utf-8') as out:
            out.write(text)
    except FileExistsError:
        print('Kept', name)
    else:
        print('Created', name)


def main():
    os.umask(0o077)
    for name in ('.env', 'functions/.env', 'functions/.env.local',
                 'functions/.secret.local', 'local.properties'):
        create(name, (ROOT / (name + '.example')).read_text(encoding='utf-8'))

    # Never select a real deployment target by default during local testing.
    projects = {'default': 'demo-quizx'}
    client = ROOT / 'app/google-services.json'
    if client.exists():
        projects['android'] = json.loads(client.read_text(encoding='utf-8'))['project_info']['project_id']
    create('.firebaserc', json.dumps({'projects': projects}, indent=2) + '\n')


if __name__ == '__main__':
    main()
