import yaml

with open('src/main/resources/application.yaml', 'r', encoding='utf-8') as f:
    config = yaml.safe_load(f)

# Change datasource config to H2 in-memory database
config['spring']['datasource'] = {
    'url': 'jdbc:h2:mem:vrpano;DB_CLOSE_DELAY=-1;MODE=MySQL',
    'username': 'sa',
    'password': '',
    'driver-class-name': 'org.h2.Driver'
}
config['spring']['h2'] = {
    'console': {
        'enabled': True,
        'path': '/h2-console'
    }
}

with open('src/main/resources/application.yaml', 'w', encoding='utf-8') as f:
    yaml.safe_dump(config, f, allow_unicode=True)

print("Modified application.yaml to use H2 Database.")
