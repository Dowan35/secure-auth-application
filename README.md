# secure-auth-application

## Setup WSL rapide :

### Dans WSL (Ubuntu)
curl -fsSL https://deb.nodesource.com/setup_20.x | sudo -E bash -
sudo apt-get install -y nodejs

cd secure-qr-demo/backend
npm install

### Variables d'environnement pour cette session

Remplir ces 2 fichiers (enlever .example si besoin):
    android-app\local.properties
    backend\.env

Puis dans wsl faire :

npm start