# DEVOPS : projet d'apprentissage DevOps de bout en bout

Une petite application (frontend, API, base de données) utilisée comme fil rouge pour apprendre la chaîne DevOps complète : conteneurs, intégration continue, publication d'images, Kubernetes, supervision et bonnes pratiques de sécurité.

## Architecture

```mermaid
flowchart LR
    U[Navigateur] --> F[Frontend Next.js :3000]
    F --> A[API Spring Boot :8080]
    A --> D[(PostgreSQL :5432)]
    P[Prometheus] -- "scrape /actuator/prometheus" --> A
    G[Grafana] --> P
```

| Composant | Technologie | Rôle |
|---|---|---|
| Frontend | Next.js (TypeScript) | Affiche la liste des messages |
| API | Spring Boot, Java 21 | Expose `/hello`, `/messages` et les métriques |
| Base de données | PostgreSQL 17 | Stocke les messages |
| Migrations | Flyway | Crée et versionne le schéma de la base |
| Supervision | Prometheus + Grafana | Collecte et affiche les métriques de l'API |

## Structure du dépôt

```
.
├── src/                      # Code de l'API Spring Boot
│   └── main/resources/db/migration/   # Migrations Flyway (V1__...sql)
├── frontend/                 # Application Next.js + son Dockerfile
├── k8s/
│   ├── devops.yaml           # Base, API et frontend sur Kubernetes
│   └── monitoring.yaml       # Prometheus et Grafana
├── .github/
│   ├── workflows/ci.yml      # Pipeline GitHub Actions
│   └── dependabot.yml        # Mises à jour de dépendances
├── Dockerfile                # Image de l'API (build multi-étapes)
├── docker-compose.yml        # Lancement local de toute la pile
└── pom.xml
```

## Lancer en local avec Docker Compose

Prérequis : Docker Desktop.

```bash
docker compose up --build
```

- Frontend : http://localhost:3000
- API : http://localhost:8080/messages

Ajouter un message :

```bash
curl -X POST localhost:8080/messages \
  -H "Content-Type: application/json" \
  -d '{"content":"salut"}'
```


## Pipeline CI/CD (GitHub Actions)

À chaque `git push` sur `main` :

1. **build** : compilation et tests de l'API avec une base PostgreSQL de test, construction de l'image Docker, scan de l'image avec **Trivy** (le pipeline échoue si une faille HIGH ou CRITICAL est trouvée).
2. **frontend** : `npm ci`, audit des dépendances (`npm audit`), build Next.js, construction de l'image Docker et scan Trivy.
3. **lint** : vérification du style du code du frontend avec ESLint.
4. **publish** : si les trois jobs précédents réussissent, publication des images sur **GitHub Container Registry**, taguées avec le SHA du commit :
   - `ghcr.io/soul-techs/devops-api:<sha>`
   - `ghcr.io/soul-techs/devops-frontend:<sha>`
5. **update-manifests** : remplace les tags d'image dans `k8s/devops.yaml` par le SHA du commit publié et enregistre le changement dans Git.

**Dependabot** propose chaque semaine des mises à jour pour Maven, Docker et GitHub Actions.

## Déploiement sur Kubernetes (kind)

Prérequis : Docker Desktop, `kind`, `kubectl`.

```bash
# 1. Créer le cluster local
kind create cluster --name devops

# 2. Créer le secret de la base (jamais dans Git)
kubectl create secret generic db-secret \
  --from-literal=POSTGRES_USER=devops \
  --from-literal=POSTGRES_PASSWORD=VOTRE_MOT_DE_PASSE

# 3. Déployer la base, l'API et le frontend
kubectl apply -f k8s/devops.yaml
kubectl get pods -w
```

Les images des Deployments pointent vers GHCR (tag = SHA d'un commit publié). Pour déployer une autre version, il suffit de changer ce tag dans `k8s/devops.yaml` puis de relancer `kubectl apply`.

Accéder à l'application :



```bash
kubectl port-forward svc/frontend 3000:3000
kubectl port-forward svc/app 8080:8080
```

## Supervision
![Memoire JVM dans grafan](/docs/grafana.png)

```bash
kubectl create secret generic grafana-secret \
  --from-literal=GF_SECURITY_ADMIN_USER=admin \
  --from-literal=GF_SECURITY_ADMIN_PASSWORD=VOTRE_MOT_DE_PASSE

kubectl apply -f k8s/monitoring.yaml
kubectl port-forward svc/grafana 3001:3000
```

- L'API expose ses métriques sur `/actuator/prometheus` (Spring Actuator + Micrometer).
- Prometheus les collecte toutes les 15 secondes.
- Grafana est connecté à Prometheus par un fichier de provisionnement : http://localhost:3001.


## Déploiement continu avec Argo CD (GitOps)

Git est la source de vérité : **Argo CD** surveille le dossier `k8s/` du dépôt et synchronise le cluster avec ce qui y est décrit.

```mermaid
flowchart LR
    A["git push"] --> B["GitHub Actions : lint, tests, scan"]
    B --> C["Publication des images sur GHCR"]
    C --> D["update-manifests : commit du nouveau SHA dans k8s/"]
    D --> E["Argo CD détecte le changement"]
    E --> F["Cluster Kubernetes mis à jour"]
```

Installation :

```bash
kubectl create namespace argocd
kubectl apply -n argocd --server-side --force-conflicts \
  -f https://raw.githubusercontent.com/argoproj/argo-cd/stable/manifests/install.yaml

kubectl apply -f argocd/app.yaml
kubectl port-forward svc/argocd-server -n argocd 8081:443
```

L'interface est disponible sur https://localhost:8081 (utilisateur `admin`, mot de passe dans le secret `argocd-initial-admin-secret`).

L'application est configurée avec `selfHeal: true` (toute modification manuelle du cluster est annulée) et `prune: false` (aucune ressource n'est supprimée automatiquement).
## Sécurité

-
- Conteneurs exécutés **sans root** (`runAsNonRoot`, identifiants numériques) et `allowPrivilegeEscalation: false`.
- **Limites de ressources** (`requests` et `limits`) sur chaque pod.
- Mots de passe stockés dans des **Secrets Kubernetes** créés en ligne de commande, jamais dans le dépôt.
- Seuls les points `health` et `prometheus` d'Actuator sont exposés.
- Requêtes SQL à **paramètres liés** (pas de concaténation de chaînes).
- Analyse automatique des images (Trivy), des dépendances npm (`npm audit`) et Maven (Dependabot).

## Ce que ce projet m'a appris

- Écrire un `Dockerfile` multi-étapes et orchestrer plusieurs services avec Docker Compose.
- Versionner un schéma de base avec Flyway et comprendre pourquoi le nom d'un fichier de migration compte.
- Construire un pipeline CI qui teste, scanne et publie.
- Lire un état Kubernetes : `Pending`, `CrashLoopBackOff`, `ImagePullBackOff`, `OOMKilled`, et le réflexe `kubectl describe` puis `kubectl logs`.
- Mises à jour progressives, auto-guérison, limites de ressources.
- Observer une application avec Prometheus et Grafana.

## Pistes d'amélioration

- Déploiement continu avec **Argo CD** (mise à jour automatique du cluster depuis Git).
- Un point d'entrée unique (Ingress ou Gateway API).
- **NetworkPolicies** pour limiter les échanges entre pods.
- Tests d'intégration avec Testcontainers.
- Épingler les versions des images tierces (`prom/prometheus`, `grafana/grafana`) au lieu de `latest`.

- Écrire et déboguer des fichiers de pipeline YAML (jobs, dépendances `needs`, permissions).
- Le principe GitOps : décrire l'état voulu dans Git et laisser un outil l'appliquer.
