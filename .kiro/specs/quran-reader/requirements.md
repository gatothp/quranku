# Requirements Document

## Introduction

This document defines the requirements for an Android mobile application for reading the Quran. The Quran content is presented as page images: a complete Mushaf consists of 604 pages stored in PNG image format. The application supports multiple Mushaf editions, each stored under `files/mushaf/{edition}/` and organized into 30 folders by juz (`juz-01` through `juz-30`), where each Page_Image is named by its Page_Number (e.g., `files/mushaf/madinah/juz-01/1.png` through `files/mushaf/madinah/juz-30/604.png`). The Madinah edition (`madinah`) is the edition available at release. All supported editions follow the same 604-page layout, so the Surat_Page_Index, Ayat_Index, and Juz_Index apply to every edition. The application provides navigation and reading aids through five primary menu features: Bookmarks, Surat, Go to, Search ayat, and Statistics, alongside the core page-reading display.

The application enables a reader to view Quran pages in both portrait and landscape orientation, navigate between them, toggle a dark reading mode that inverts the page colors, view the Indonesian Kemenag translations of the ayats on the current page, save and customize up to five bookmarks, browse by chapter (surat) and part (juz), jump directly to a specific ayat, search for ayats by text, view the Indonesian Kemenag translation of a selected ayat, and select among the available Mushaf editions. The application targets Android phones and tablets and adapts its layout to varying screen sizes.

The surat, ayat, and page reference data is provided by the spreadsheet `files/quran.xlsx`. Its "Quran Pages" sheet lists, for each row, a surat name, a starting ayat number, an ending ayat number, and the Page_Number on which that ayat range appears. The 114 surat appear in canonical order, so each surat's position in the list determines its surat number (1 to 114). Juz boundaries are obtained from the "Juz Pages" sheet of the same workbook (the Juz_Index), which maps each juz number (1 to 30) to the Page_Number of its first page. The searchable ayat text used by the Search ayat feature is the Indonesian Kemenag translation, stored one ayat per file at `files/terjemahan/kemenag/{surat}/{ayat}.txt`, with the Indonesian surat name stored at `files/terjemahan/kemenag/{surat}/name.txt`.

## Glossary

- **Quranku**: The Android mobile application named Quranku that displays Quran page images and provides navigation features.
- **Page_Viewer**: The component responsible for rendering and navigating Quran page images.
- **Page_Image**: A PNG image file representing one of the 604 pages of the Mushaf, belonging to a specific Mushaf_Edition.
- **Mushaf_Edition**: A selectable edition of the Mushaf page images, stored under `files/mushaf/{edition}/` (e.g., `madinah`). Every edition contains the same 604 pages organized into 30 juz folders. The set of available editions is determined by the subfolders present under `files/mushaf/`.
- **Page_Number**: An integer identifier for a Quran page, ranging from 1 to 604 inclusive.
- **Mushaf**: The complete printed-style Quran, consisting of 604 pages.
- **Surat**: A chapter of the Quran. There are 114 surat, each identified by a surat number (1 to 114) and a name.
- **Ayat**: A verse of the Quran, identified by a surat number and an ayat number within that surat.
- **Juz**: A part (section) of the Quran. There are 30 juz, each identified by a juz number (1 to 30). Page images are grouped into folders by juz.
- **Static_Bookmark**: A saved reference to a specific Page_Number with a customizable name that is permanently tied to the page on which it was created. Static_Bookmarks are not moveable; they can only be deleted, not reassigned to a different Page_Number. The application supports a maximum of 5 Static_Bookmarks.
- **Dynamic_Bookmark**: A single saved reference to a specific Page_Number with a customizable name that tracks reading progress. Only one Dynamic_Bookmark exists at a time; creating a new Dynamic_Bookmark at any Page_Number automatically deletes the previous Dynamic_Bookmark. The Dynamic_Bookmark is analogous to a physical bookmark in a book — it moves with the reader's current position.
- **Tilawah_Bookmark**: A single saved reference to a specific Page_Number with a customizable name that moves with reading progress, like the Dynamic_Bookmark. Only one Tilawah_Bookmark exists at a time; setting it again at any Page_Number advances it to that page and deletes the previous Tilawah_Bookmark. Its distinct purpose is to record reading progress over time: whenever it advances forward to a greater Page_Number, the number of pages advanced is recorded as a Reading_Event for the calendar day on which the advance occurred.
- **Reading_Event**: A recorded entry of forward reading progress derived from the Tilawah_Bookmark, consisting of a count of pages read (a positive integer) and the calendar date on which the forward advance occurred.
- **Bookmark_Manager**: The component that creates, names, stores, and navigates all three bookmark types: Static_Bookmarks, the Dynamic_Bookmark, and the Tilawah_Bookmark. The Bookmark_Manager also records Reading_Events when the Tilawah_Bookmark advances forward.
- **Statistics_View**: The component that displays the number of pages read for the current day, current week, and current month, computed from the recorded Reading_Events.
- **Surat_Index**: The component that lists surat and juz and navigates to a selected entry.
- **Go_To**: The component that navigates directly to a specified ayat.
- **Ayat_Search**: The component that searches ayats by text and returns matching results.
- **Translation_View**: The component that displays the Indonesian Kemenag translation of a selected Ayat, identified by its surat number and ayat number.
- **Edition_Selector**: The component that lists the available Mushaf_Editions and switches the active edition.
- **Surat_Page_Index**: The reference data from the "Quran Pages" sheet of `files/quran.xlsx` mapping each row's surat name, starting ayat number, and ending ayat number to a Page_Number. Surat numbers (1 to 114) are derived from the canonical order of surat in this data.
- **Ayat_Index**: The reference data that resolves a given Ayat (surat number and ayat number) to the Page_Number on which it appears, built from the Surat_Page_Index ayat ranges.
- **Page_Ayat_Index**: The reference data that resolves a given Page_Number to the set of Ayats appearing on that page, derived from the Surat_Page_Index rows whose Page_Number equals that page.
- **Dark_Mode**: A reading display setting for the Page_Image. The source Page_Images contain black Arabic letters on a white background. When Dark_Mode is enabled, the Page_Image is rendered with its colors inverted, producing white letters on a dark background; when disabled, the original black-on-white image is shown.
- **Ayat_Text_Data**: The Indonesian Kemenag translation text of each Ayat, stored one ayat per file at `files/terjemahan/kemenag/{surat}/{ayat}.txt`, used as the searchable text by the Ayat_Search feature and as the text shown by the Translation_View feature.
- **Juz_Index**: The reference data mapping each juz number (1 to 30) to the Page_Number of its first page, provided by the "Juz Pages" sheet of `files/quran.xlsx`.
- **Surat_Name**: The name of a surat. The transliterated name is available from the Surat_Page_Index, and the Indonesian name is available from `files/terjemahan/kemenag/{surat}/name.txt`.

## Requirements

### Requirement 1: Display Quran Pages

**User Story:** As a reader, I want to view Quran pages as images, so that I can read the Mushaf on my Android device.

#### Acceptance Criteria

1. WHEN the Quranku is opened for the first time after installation, THE Page_Viewer SHALL display the Page_Image corresponding to Page_Number 1.
2. WHEN a Page_Number between 1 and 604 inclusive is requested, THE Page_Viewer SHALL display the Page_Image corresponding to that Page_Number within 1 second.
3. IF a requested Page_Number is less than 1 or greater than 604, THEN THE Page_Viewer SHALL reject the request and continue displaying the current Page_Image.
4. IF the Page_Image file for a requested Page_Number cannot be loaded, THEN THE Page_Viewer SHALL keep the current Page_Image visible AND display an error message identifying the Page_Number that could not be loaded.
5. WHEN the Quranku is reopened after having been closed at least once, THE Page_Viewer SHALL display the Page_Image corresponding to the Page_Number that was displayed when the Quranku was last closed.

### Requirement 2: Navigate Between Pages

**User Story:** As a reader, I want to move between pages, so that I can read through the Quran sequentially.

#### Acceptance Criteria

1. WHEN the reader performs a horizontal swipe gesture from right to left across the Page_Viewer, THE Page_Viewer SHALL display the Page_Image whose Page_Number is one greater than the current Page_Number within 500 milliseconds of gesture completion.
2. WHEN the reader performs a horizontal swipe gesture from left to right across the Page_Viewer, THE Page_Viewer SHALL display the Page_Image whose Page_Number is one less than the current Page_Number within 500 milliseconds of gesture completion.
3. IF the current Page_Number is 604 AND the reader performs a horizontal swipe gesture from right to left, THEN THE Page_Viewer SHALL continue displaying Page_Number 604 and SHALL present a visible boundary indication that no further next page exists.
4. IF the current Page_Number is 1 AND the reader performs a horizontal swipe gesture from left to right, THEN THE Page_Viewer SHALL continue displaying Page_Number 1 and SHALL present a visible boundary indication that no further previous page exists.
5. IF a horizontal swipe gesture travels a distance less than 20 percent of the Page_Viewer width before release, THEN THE Page_Viewer SHALL continue displaying the current Page_Number.

### Requirement 3: Manage Bookmarks

**User Story:** As a reader, I want to save and name bookmarks of three types — static bookmarks for permanently marking important pages, a dynamic bookmark for tracking my reading position, and a tilawah bookmark that records my reading progress over time — so that I can return to specific pages later and measure how much I have read.

#### Acceptance Criteria

**Static Bookmarks**

1. WHEN the reader requests to add a Static_Bookmark AND fewer than 5 Static_Bookmarks exist, THE Bookmark_Manager SHALL create a Static_Bookmark referencing the current Page_Number and persist it.
2. IF the reader requests to add a Static_Bookmark AND 5 Static_Bookmarks already exist, THEN THE Bookmark_Manager SHALL reject the request, retain all existing Static_Bookmarks unchanged, and display a message stating that the maximum of 5 static bookmarks is reached.
3. THE Bookmark_Manager SHALL preserve each Static_Bookmark at the Page_Number on which it was created and SHALL provide no mechanism to reassign a Static_Bookmark to a different Page_Number.

**Dynamic Bookmark**

4. WHEN the reader requests to set the Dynamic_Bookmark, THE Bookmark_Manager SHALL create a Dynamic_Bookmark referencing the current Page_Number, automatically delete any previously existing Dynamic_Bookmark, and persist the new Dynamic_Bookmark.
5. WHILE a Dynamic_Bookmark exists AND the reader requests to set the Dynamic_Bookmark again at any Page_Number, THE Bookmark_Manager SHALL replace the existing Dynamic_Bookmark with a new Dynamic_Bookmark referencing the current Page_Number without displaying a limit error.

**Tilawah Bookmark**

6. WHEN the reader requests to set the Tilawah_Bookmark AND no Tilawah_Bookmark exists, THE Bookmark_Manager SHALL create a Tilawah_Bookmark referencing the current Page_Number and persist the new Tilawah_Bookmark.
7. WHILE a Tilawah_Bookmark exists AND the reader requests to set the Tilawah_Bookmark again at any Page_Number, THE Bookmark_Manager SHALL advance the Tilawah_Bookmark to reference the current Page_Number, delete the previously existing Tilawah_Bookmark, and persist the change without displaying a limit error.
8. WHEN the Tilawah_Bookmark is set to a current Page_Number that is greater than its previous referenced Page_Number, THE Bookmark_Manager SHALL record a Reading_Event whose pages-read count equals the current Page_Number minus the previous Page_Number and whose date is the current device-local calendar date, and SHALL persist the Reading_Event.
9. IF the Tilawah_Bookmark is set to a current Page_Number that is less than or equal to its previous referenced Page_Number, THEN THE Bookmark_Manager SHALL advance the Tilawah_Bookmark to the current Page_Number, record no Reading_Event, and leave all previously recorded Reading_Events unchanged.

**Naming Rules (apply to all three types)**

10. WHEN the reader provides a non-empty name of 1 to 50 characters for a Static_Bookmark, Dynamic_Bookmark, or Tilawah_Bookmark, THE Bookmark_Manager SHALL store the provided name with that bookmark.
11. IF the reader provides an empty or whitespace-only name when adding or renaming a Static_Bookmark, Dynamic_Bookmark, or Tilawah_Bookmark, THEN THE Bookmark_Manager SHALL assign a default name that includes the referenced Page_Number.
12. IF the reader provides a name longer than 50 characters when adding or renaming a Static_Bookmark, Dynamic_Bookmark, or Tilawah_Bookmark, THEN THE Bookmark_Manager SHALL reject the name, retain any previously stored name for that bookmark, and display a message identifying the 50-character maximum name length.

**Bookmarks List**

13. WHEN the reader opens the Bookmarks menu, THE Bookmark_Manager SHALL display a list containing all stored Static_Bookmarks, the Dynamic_Bookmark (if one exists), and the Tilawah_Bookmark (if one exists), showing for each entry its name, its referenced Page_Number, and its type (static, dynamic, or tilawah reading-progress) so the three types are clearly distinguished.
14. WHEN the reader opens the Bookmarks menu AND no Static_Bookmarks, no Dynamic_Bookmark, and no Tilawah_Bookmark are stored, THE Bookmark_Manager SHALL display a message stating that no bookmarks exist.
15. WHEN the reader selects any bookmark entry from the Bookmarks menu, THE Page_Viewer SHALL display the Page_Image referenced by that bookmark.

**Rename and Delete**

16. WHEN the reader requests to rename an existing Static_Bookmark, Dynamic_Bookmark, or Tilawah_Bookmark with a new non-empty name of 1 to 50 characters, THE Bookmark_Manager SHALL replace the stored name of that bookmark with the new name and persist the change.
17. WHEN the reader requests to delete an existing Static_Bookmark, THE Bookmark_Manager SHALL remove that Static_Bookmark from storage and persist the change.
18. WHEN the reader requests to delete the Dynamic_Bookmark, THE Bookmark_Manager SHALL remove the Dynamic_Bookmark from storage and persist the change.
19. WHEN the reader requests to delete the Tilawah_Bookmark, THE Bookmark_Manager SHALL remove the Tilawah_Bookmark from storage, leave all previously recorded Reading_Events unchanged, and persist the change.

**Persistence**

20. THE Bookmark_Manager SHALL persist all stored Static_Bookmarks, the Dynamic_Bookmark (if one exists), the Tilawah_Bookmark (if one exists), and all recorded Reading_Events across application restarts.

### Requirement 4: Browse Surat and Juz

**User Story:** As a reader, I want to browse the list of surat and juz, so that I can navigate to a chapter or part.

#### Acceptance Criteria

1. WHEN the reader opens the Surat menu, THE Surat_Index SHALL display a single scrollable list that interleaves the 30 juz header rows with the 114 surat rows in reading order, such that each juz header row is followed by the surat rows whose first ayat begins within that juz, with juz header rows ordered in ascending order by juz number and surat rows ordered in ascending order by surat number.
2. WHEN the Surat_Index displays a surat row, THE Surat_Index SHALL show the surat number on the leading side, the surat name, and the Page_Number on which that surat's first ayat begins on the trailing side, and SHALL show no other surat attribute, excluding revelation type and ayat count.
3. WHEN the Surat_Index displays a juz header row, THE Surat_Index SHALL show the juz label including its juz number and the Page_Number of the juz's first page on the trailing side, as given by the Juz_Index.
4. WHEN the reader selects a surat row from the list, THE Page_Viewer SHALL display the Page_Image on which the first ayat of the selected surat begins, as mapped by the Ayat_Index.
5. WHEN the reader selects a juz header row from the list, THE Page_Viewer SHALL display the Page_Image of the first page of the selected juz, as given by the Juz_Index.
6. IF a selected surat number is not between 1 and 114 inclusive, THEN THE Surat_Index SHALL reject the selection, keep the current Page_Image displayed, and display a message identifying that the valid surat number range is 1 to 114.
7. IF a selected juz number is not between 1 and 30 inclusive, THEN THE Surat_Index SHALL reject the selection, keep the current Page_Image displayed, and display a message identifying that the valid juz number range is 1 to 30.
8. IF the Page_Image for a selected surat or juz cannot be loaded, THEN THE Page_Viewer SHALL keep the current Page_Image visible AND display an error message identifying the Page_Number that could not be loaded.

### Requirement 5: Go To a Specific Ayat

**User Story:** As a reader, I want to navigate directly to a specific ayat, so that I can quickly find a known verse.

#### Acceptance Criteria

1. WHEN the reader opens the Go to menu, THE Go_To SHALL accept a surat number between 1 and 114 inclusive and an ayat number greater than or equal to 1 as input.
2. WHEN the reader submits a surat number between 1 and 114 inclusive AND an ayat number that exists within the specified surat, THE Page_Viewer SHALL display the Page_Image on which the specified Ayat begins, as mapped by the Ayat_Index.
3. IF the submitted surat number is not between 1 and 114 inclusive, THEN THE Go_To SHALL reject the input AND display a message identifying the valid surat number range AND continue displaying the current Page_Image.
4. IF the submitted ayat number is less than 1 OR does not exist within the specified surat, THEN THE Go_To SHALL reject the input AND display a message stating that the ayat number is not valid for the specified surat AND continue displaying the current Page_Image.
5. IF the submitted surat number or ayat number is empty or not a whole number, THEN THE Go_To SHALL reject the input AND display a message requesting a whole-number surat number and ayat number.

### Requirement 6: Search Ayat

**User Story:** As a reader, I want to search ayats by text, so that I can find verses without knowing their location.

#### Acceptance Criteria

1. WHEN the reader opens the Search ayat menu, THE Ayat_Search SHALL accept a text query of 1 to 200 characters as input.
2. WHEN the reader submits a text query containing at least 1 non-whitespace character, THE Ayat_Search SHALL display, within 2 seconds, the list of ayats whose Indonesian Kemenag translation text in the Ayat_Text_Data contains the query, showing for each match the surat number, ayat number, referenced Page_Number, and a snippet of the matching translation text.
3. WHEN the Ayat_Search displays matching ayats, THE Ayat_Search SHALL order the results in ascending order by surat number, and within the same surat in ascending order by ayat number.
4. IF the number of matching ayats exceeds 50, THEN THE Ayat_Search SHALL display the first 50 results in the defined order and indicate that additional matches exist.
5. IF a submitted text query matches no ayat, THEN THE Ayat_Search SHALL display a message stating that no matching ayat was found.
6. WHEN the reader selects an ayat from the search results, THE Page_Viewer SHALL display the Page_Image containing the selected Ayat.
7. IF a submitted text query is empty or contains only whitespace characters, THEN THE Ayat_Search SHALL reject the query and display a message requesting search text.

### Requirement 7: Locate Page Images

**User Story:** As a reader, I want the application to load the correct page image from storage, so that the displayed page matches the requested Page_Number.

#### Acceptance Criteria

1. WHEN a Page_Number in the range 1 to 604 is requested, THE Page_Viewer SHALL resolve the Page_Image file path under the active Mushaf_Edition folder `files/mushaf/{edition}/` from the juz folder (`juz-01` to `juz-30`) whose page range contains that Page_Number.
2. WHERE a Page_Image file is stored within a juz folder of the active Mushaf_Edition under `files/mushaf/{edition}/`, THE Page_Viewer SHALL load the PNG file whose name, excluding the file extension, equals the requested Page_Number.
3. THE Ayat_Index SHALL map each Ayat to the Page_Number, in the range 1 to 604, on which that Ayat begins, using the surat-name, ayat-range, and Page_Number rows of the Surat_Page_Index.
4. THE Surat_Index SHALL derive each surat number (1 to 114) from the canonical order of surat names in the Surat_Page_Index, and SHALL obtain each juz's first Page_Number from the Juz_Index.
5. IF a requested Page_Number is outside the range 1 to 604, THEN THE Page_Viewer SHALL reject the request without loading any Page_Image and SHALL present an indication that the requested page does not exist.
6. IF the resolved Page_Image file path does not exist or the PNG file cannot be loaded, THEN THE Page_Viewer SHALL retain the currently displayed page and SHALL present an indication that the page image could not be loaded.

### Requirement 8: View Ayat Translation

**User Story:** As a reader, I want to read the Indonesian translation of a specific ayat, so that I can understand its meaning.

#### Acceptance Criteria

1. WHEN the reader requests the translation of an Ayat identified by a surat number between 1 and 114 inclusive and an ayat number that exists within that surat, THE Translation_View SHALL display the Indonesian Kemenag translation text for that Ayat from the Ayat_Text_Data.
2. WHEN the reader selects an ayat from the Ayat_Search results, THE Translation_View SHALL display the Indonesian Kemenag translation of the selected Ayat.
3. WHEN the Translation_View displays an Ayat translation, THE Translation_View SHALL show the surat number, the Indonesian Surat_Name, the ayat number, and the Page_Number on which that Ayat begins.
4. WHEN the reader requests to open the page of the Ayat shown in the Translation_View, THE Page_Viewer SHALL display the Page_Image on which that Ayat begins, as mapped by the Ayat_Index.
5. IF the translation text file for a requested Ayat cannot be loaded, THEN THE Translation_View SHALL display a message indicating that the translation for that Ayat is unavailable.
6. WHEN the reader activates the translation control while viewing the Page_Viewer, THE Translation_View SHALL display the Indonesian Kemenag translation of every Ayat appearing on the current Page_Number, as determined by the Page_Ayat_Index, ordered in ascending order by surat number and within the same surat in ascending order by ayat number.
7. WHEN the Translation_View displays the translations for the current page, THE Translation_View SHALL show, for each Ayat, its surat number, the Indonesian Surat_Name, and its ayat number.

### Requirement 9: Select Mushaf Edition

**User Story:** As a reader, I want to choose among available Mushaf editions, so that I can read the page style I prefer.

#### Acceptance Criteria

1. THE Edition_Selector SHALL determine the set of available Mushaf_Editions from the subfolders present under `files/mushaf/`.
2. WHEN the Quranku is opened for the first time after installation, THE Quranku SHALL set the Madinah edition (`madinah`) as the active Mushaf_Edition.
3. WHEN the reader opens the Edition_Selector, THE Edition_Selector SHALL display the list of available Mushaf_Editions and indicate which one is active.
4. WHEN the reader selects an available Mushaf_Edition, THE Page_Viewer SHALL display the Page_Image for the current Page_Number from the newly selected edition.
5. THE Quranku SHALL persist the selected Mushaf_Edition across application restarts.
6. IF the active Mushaf_Edition has no loadable Page_Image for a requested Page_Number, THEN THE Page_Viewer SHALL retain the currently displayed page AND display a message that the page is unavailable in the selected edition.

### Requirement 10: Support Portrait and Landscape Orientation

**User Story:** As a reader, I want the app to work in both portrait and landscape, so that I can read in whichever orientation I hold my device.

#### Acceptance Criteria

1. WHERE the device is in portrait orientation, THE Page_Viewer SHALL display the current Page_Image so that the whole Page_Image is visible within the screen.
2. WHERE the device is in landscape orientation, THE Page_Viewer SHALL display the current Page_Image scaled to occupy the full screen width, and SHALL allow vertical scrolling to view any portion of the Page_Image that extends beyond the visible vertical area.
3. WHEN the device orientation changes between portrait and landscape, THE Page_Viewer SHALL preserve the current Page_Number and re-apply the display rule for the new orientation.
4. WHERE the application runs on a phone or a tablet, THE Page_Viewer SHALL apply the orientation-specific display rule to the available screen area for that device's screen size.

### Requirement 11: Dark Reading Mode

**User Story:** As a reader, I want a dark mode that inverts the page colors, so that I can read comfortably in low light.

#### Acceptance Criteria

1. WHEN the reader enables Dark_Mode while viewing a Page_Image, THE Page_Viewer SHALL render the current Page_Image with its colors inverted, so that the source black-letters-on-white-background image is shown as white letters on a dark background.
2. WHEN the reader disables Dark_Mode, THE Page_Viewer SHALL display the current Page_Image with its original black-on-white colors.
3. WHILE Dark_Mode is enabled, WHEN the reader navigates to a different Page_Number, THE Page_Viewer SHALL display the newly displayed Page_Image with its colors inverted.
4. THE Quranku SHALL persist the Dark_Mode setting across application restarts.

### Requirement 12: View Reading Statistics

**User Story:** As a reader, I want to see how many pages I have read today, this week, and this month, so that I can track my reading progress over time.

#### Acceptance Criteria

1. WHEN the reader selects the Statistics menu entry, THE Statistics_View SHALL display the number of pages read for the current day, the number of pages read for the current week, and the number of pages read for the current month.
2. THE Statistics_View SHALL compute the current-day pages-read total as the sum of the pages-read counts of all Reading_Events whose date falls on the current device-local calendar day.
3. THE Statistics_View SHALL compute the current-week pages-read total as the sum of the pages-read counts of all Reading_Events whose date falls within the current device-local calendar week.
4. THE Statistics_View SHALL compute the current-month pages-read total as the sum of the pages-read counts of all Reading_Events whose date falls within the current device-local calendar month.
5. WHERE no Reading_Event has been recorded for a given period (day, week, or month), THE Statistics_View SHALL display 0 pages read for that period.
6. THE Statistics_View SHALL determine the boundaries of the current day, current week, and current month from the device's local calendar and time zone.
7. THE Statistics_View SHALL derive all displayed pages-read totals from the Reading_Events recorded by the Bookmark_Manager, which persist across application restarts.
