# Recipes

Your recipes stay where they are, in one Google Drive folder. Meal Magician can look through that folder
and link its files to your meals, so a planned dinner is one tap away from its recipe. The app keeps a
**link, never a copy**. The decisions behind this page are PLAN.md D34; switching the feature on for a
deployment is part 10 of [[Hosting Setup]].

## Connect the folder (household owner, once)

1. Open **Household**. The **Recipe folder** card shows an address: the app's own Google account. Copy it.
2. In Google Drive, share the recipe folder with that address as **Viewer**. Untick "Notify people",
   because the address cannot receive mail. Subfolders are included.
3. Copy the folder's link from Google Drive, paste it into the card and press **Connect**.

Only the household's owner sees the card, and only a folder that **belongs to them in Google Drive** can be
connected, with the same Google account they sign in with here. Otherwise anyone who knows a folder's link
could read its file names. A folder belongs to one household at a time. Folders in a Google Workspace
shared drive cannot be connected, because they have no personal owner.

**Share the folder with the other members too**, in Google Drive. The app only links to a file; Drive
decides who may open it. A member without access sees the file's name, but Drive answers "request access".

| The card says | What to do |
|---|---|
| Google Drive does not show this folder to the app | Check that you shared it with the address on the card. A new share can take a few minutes; try again later. |
| This folder belongs to somebody else | The folder's owner in Google Drive must connect it, as the household's owner. |
| This folder is already connected | It is in use by this household or another one. Disconnect it there first. |
| This link points to a file, not a folder | Copy the link of the folder itself. |
| Files: 0, right after connecting | The share has not reached the files yet. Wait a few minutes and press **Refresh**. |
| Not every file is listed | The folder has more than 2,000 files or 200 subfolders. Move what is not a recipe out of it. |

## Find and link recipes

- **Meals → Recipes** lists every file, with the meals that use it. **Not linked yet** keeps the files no
  meal uses, and **Make a meal** starts a new meal from one of them.
- **On a meal's page**, "Add recipe" links a file at once. **On the meal form**, the recipe field does the
  same and first suggests files that look like the meal's name.
- **Fill in from the recipe** (on the meal form, while the [[AI Assistant]] is on): it reads a linked file and
  adds its ingredients and a few tags to the form. Check them, then save. It can read Google Docs, PDFs, Word
  files (`.docx`), JPEG and PNG pictures of up to 10 MB, unless the file's owner has switched off downloading.
- **The [[AI Assistant]]** can suggest recipes that have no meal yet, for a week, a slot or an occasion. It
  makes the meal, with the file linked, only when you accept or choose the suggestion.
- **Ask the wizard** what is in a recipe: "Mi kell a rakott krumplihoz?" It opens that file and answers from it.
- A meal can have up to **10** recipe files. On the weekly plan and in an occasion's menu a book icon opens
  the recipe; with several files it opens the meal's page.

Search finds any part of a file's name, with or without accents: "leves" and "husleves" both find
"Húsleves". From three letters it also finds words **inside** documents, PDFs and photos. Google does that
part, so it matches whole words, and a new file can take a while to be found by its text.

Things that may surprise you:

- **A new file is not there yet.** The file list is kept for 10 minutes. The owner can press **Refresh** on
  the Recipe folder card.
- **A file was renamed or moved.** The new name is picked up by itself. A file that left the folder is marked
  "Not found in the folder" on the meal's page and stays linked until somebody removes it.
- **A recipe on a web page** cannot be linked directly. Save the page as a PDF into the folder (on a phone:
  Share → Print → Save as PDF) and link that.
- **Drive says "request access", but you do have access.** With several Google accounts on one phone, Drive
  may open with the wrong one. Switch the account in the Drive app.
- **Google Drive can't be reached.** Meals still open and save, and the links stay. Only adding a new
  file has to wait.

## What the app can and cannot see

- The app's account can technically **read everything in the connected folder**. Keep only recipes in it.
- The app asks Google for names, types and folders. It reads what is **inside** a file only when somebody
  presses "Fill in from the recipe" for that file or asks the [[AI Assistant]] about it, and it never
  stores a copy.
- **Every member of the household sees the names of all files** in the folder, also of files they cannot open.
- What you type into a recipe search is sent to Google Drive, to search inside the files. It is not logged.
- While the [[AI Assistant]] is on, it can search the folder too. The names of the files it finds, also of
  files that no meal uses, are sent to Google Gemini, but not their links. The contents of a file go to Gemini only with "Fill in from
  the recipe" or when somebody asks the chat about that recipe.
- Another household never sees your files, although all folders are shared with the same app account.
- The public share page and the printed week show no recipes.

## Stop using it

**Disconnect** on the Recipe folder card takes the folder away from the app. Recipes already linked to meals
stay. To end the app's access as well, remove its address from the folder's sharing in Google Drive.
